/*
 * This file is part of Bisq.
 *
 * Bisq is free software: you can redistribute it and/or modify it
 * under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at
 * your option) any later version.
 *
 * Bisq is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU Affero General Public
 * License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with Bisq. If not, see <http://www.gnu.org/licenses/>.
 */

package bisq.api.web_socket;


import bisq.api.access.filter.Headers;
import bisq.api.web_socket.rest_api_proxy.WebSocketRestApiService;
import bisq.api.web_socket.subscription.SubscriptionService;
import bisq.api.web_socket.util.WebSocketIdentity;
import bisq.common.application.Service;
import bisq.common.observable.collection.ObservableSet;
import bisq.common.threading.ExecutorFactory;
import bisq.common.timer.Scheduler;
import bisq.common.util.StringUtils;
import com.google.common.annotations.VisibleForTesting;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.glassfish.grizzly.websockets.DataFrame;
import org.glassfish.grizzly.websockets.DefaultWebSocket;
import org.glassfish.grizzly.websockets.WebSocket;
import org.glassfish.grizzly.websockets.WebSocketApplication;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.stream.Collectors;

@Slf4j
public class WebSocketConnectionHandler extends WebSocketApplication implements Service {
    private static final long SESSION_CHECK_INTERVAL_SEC = 1;

    public final ExecutorService executor = ExecutorFactory.newCachedThreadPool("WebSocketConnectionHandler",
            1, 50, 30);

    private final SubscriptionService subscriptionService;
    private final WebSocketRestApiService webSocketRestApiService;
    @Getter
    private final ObservableSet<WebSocketClient> websocketClients = new ObservableSet<>();

    /** Whether a client still has access, read from the authoritative store at connection time. */
    private final Predicate<String> clientAuthorizedCheck;

    /** Whether a session still holds: it exists and has not expired. */
    private final Predicate<String> sessionValidCheck;
    private Optional<Scheduler> sessionCheckScheduler = Optional.empty();

    public WebSocketConnectionHandler(SubscriptionService subscriptionService,
                                      WebSocketRestApiService webSocketRestApiService,
                                      Predicate<String> clientAuthorizedCheck,
                                      Predicate<String> sessionValidCheck) {
        this.subscriptionService = subscriptionService;
        this.webSocketRestApiService = webSocketRestApiService;
        this.clientAuthorizedCheck = clientAuthorizedCheck;
        this.sessionValidCheck = sessionValidCheck;
    }

    @Override
    public CompletableFuture<Boolean> initialize() {
        // The handshake is the only point where the filters check the session of a WebSocket. A
        // session which expires later is found here.
        sessionCheckScheduler = Optional.of(Scheduler.run(this::disconnectEndedSessions)
                .host(this)
                .runnableName("disconnectEndedSessions")
                .periodically(SESSION_CHECK_INTERVAL_SEC, TimeUnit.SECONDS));
        return CompletableFuture.completedFuture(true);
    }

    @Override
    public CompletableFuture<Boolean> shutdown() {
        sessionCheckScheduler.ifPresent(Scheduler::stop);
        sessionCheckScheduler = Optional.empty();
        getWebSockets().forEach(WebSocket::close);
        ExecutorFactory.shutdownAndAwaitTermination(executor);
        return CompletableFuture.completedFuture(true);
    }

    @Override
    public void onConnect(WebSocket socket) {
        // todo use config to check if multiple clients are permitted
        super.onConnect(socket);
        // The handshake authenticated the client, and it can have been revoked since. Checked
        // after registering rather than before, because a check before would leave the window it
        // closes: the revocation scan could pass between the check and the registration, and the
        // connection would survive a revocation that had already reported success. Registering
        // first means either that scan finds this socket or this check finds the grant gone. The
        // grant, not the profile, which a revocation keeps until its cleanup succeeds.
        if (WebSocketIdentity.findClientId(socket)
                .filter(clientId -> !clientAuthorizedCheck.test(clientId))
                .isPresent()) {
            log.warn("Rejecting connection of a client revoked during the handshake");
            remove(socket);
            closeQuietly(socket);
            return;
        }
        log.info("Client connected: {}", socket);

        updateWebsocketClients();
    }

    @Override
    public void onClose(WebSocket webSocket, DataFrame frame) {
        super.onClose(webSocket, frame);
        clearSubscriptions(webSocket);
        log.info("Client disconnected: {}", webSocket);
        updateWebsocketClients();
    }

    @Override
    public void onMessage(WebSocket webSocket, String message) {
        // A socket dropped by disconnectClient is deregistered even when its close failed, so
        // nothing is queued for a connection the node has already given up on.
        if (!getWebSockets().contains(webSocket)) {
            log.warn("Ignoring message from a disconnected WebSocket");
            closeQuietly(webSocket);
            return;
        }
        // A message can contain the body of a REST request, for example the private key of a new user
        // identity, and older clients put their session ID into it. So the log gets only the length of a
        // message, never the message.
        log.debug("Received a message of length {}", message.length());
        CompletableFuture.runAsync(() -> {
            if (subscriptionService.canHandle(message)) {
                synchronized (webSocket) {
                    if (getWebSockets().contains(webSocket)) {
                        subscriptionService.onMessage(message, webSocket);
                    }
                }
            } else if (webSocketRestApiService.canHandle(message)) {
                webSocketRestApiService.onMessage(message, webSocket);
            } else {
                log.error("No service found for handling a message of length {}", message.length());
            }
        }, executor);
    }

    /**
     * Closes all WebSocket connections of a specific client.
     * Called after revoking a client profile to force immediate disconnection.
     * <p>
     * A client can hold more than one connection, so a failing close is caught per socket: an
     * exception escaping here would leave the client's remaining sockets connected, and a revoked
     * client must not keep a live connection. A close that fails cannot be forced at this level,
     * so the socket is unsubscribed and deregistered anyway, which stops the data it had already
     * subscribed to. New subscriptions are refused by the authorization in
     * {@code SubscriptionService}, which reads the grant this revocation has removed.
     *
     * @param clientId The client ID whose connections should be closed
     */
    public void disconnectClient(String clientId) {
        // Deregistered before closing, so a socket whose close fails is already rejected by
        // onMessage. A handshake still in flight is not in this snapshot; onConnect revalidates
        // against the store after registering, which is what covers that ordering.
        List<WebSocket> sockets = getWebSockets().stream()
                .filter(webSocket -> WebSocketIdentity.findClientId(webSocket).filter(clientId::equals).isPresent())
                .toList();
        sockets.forEach(this::remove);
        sockets.forEach(webSocket -> {
            log.info("Disconnecting revoked client: {}", clientId);
            try {
                webSocket.close();
            } catch (Exception e) {
                log.warn("Could not close WebSocket of revoked client {}", clientId, e);
            } finally {
                // Applied regardless of whether the close succeeded. Existing subscriptions are
                // authorized once, when they are taken out, so nothing re-checks them on the way
                // out: dropping them here is what stops data reaching a revoked client whose
                // socket stayed alive. Normally the close triggers onClose which does the same,
                // which is exactly why a failing close would otherwise leave them streaming.
                // Idempotent, so the onClose after a successful close is harmless.
                clearSubscriptions(webSocket);
            }
        });
        updateWebsocketClients();
    }

    /**
     * Closes all WebSocket connections whose session no longer holds.
     * <p>
     * The REST API checks the session with each request. A WebSocket is authenticated at the
     * handshake only, so without this check a connection outlives the session which opened it, and
     * its subscriptions keep delivering data after the session expired. A connection without a
     * session is not affected: without session handling there is none to expire. The sockets are
     * dropped by the same rules as in {@link #disconnectClient(String)}.
     */
    @VisibleForTesting
    void disconnectEndedSessions() {
        List<WebSocket> sockets = getWebSockets().stream()
                .filter(webSocket -> WebSocketIdentity.findSessionId(webSocket)
                        .filter(sessionId -> !sessionValidCheck.test(sessionId))
                        .isPresent())
                .toList();
        if (sockets.isEmpty()) {
            return;
        }
        sockets.forEach(this::remove);
        sockets.forEach(webSocket -> {
            log.info("Disconnecting a client whose session has ended");
            try {
                webSocket.close();
            } catch (Exception e) {
                log.warn("Could not close the WebSocket of an ended session", e);
            } finally {
                clearSubscriptions(webSocket);
            }
        });
        updateWebsocketClients();
    }

    private void clearSubscriptions(WebSocket webSocket) {
        // The socket has already been deregistered. Wait for any subscription that observed it
        // registered to finish before clearing its entries. Later requests skip registration.
        synchronized (webSocket) {
            subscriptionService.onConnectionClosed(webSocket);
        }
    }

    private void closeQuietly(WebSocket webSocket) {
        try {
            webSocket.close();
        } catch (Exception e) {
            log.debug("Repeated close of an already dropped WebSocket failed", e);
        }
    }

    private void updateWebsocketClients() {
        try {
            websocketClients.setAll(getWebSockets().stream().map(webSocket -> {
                Optional<String> clientId = WebSocketIdentity.findClientId(webSocket);
                Optional<String> clientAddress = Optional.empty();
                Optional<String> userAgent = Optional.empty();
                if (webSocket instanceof DefaultWebSocket defaultWebSocket) {
                    HttpServletRequest request = defaultWebSocket.getUpgradeRequest();
                    if (request != null) {
                        // Get remote address directly from the request
                        String clientAddressHeader = request.getRemoteAddr();
                        if (StringUtils.isNotEmpty(clientAddressHeader)) {
                            clientAddress = Optional.of(clientAddressHeader);
                        }

                        // Get userAgent from HTTP headers
                        String userAgentHeader = request.getHeader(Headers.USER_AGENT);
                        if (StringUtils.isNotEmpty(userAgentHeader)) {
                            userAgent = Optional.of(userAgentHeader);
                        }
                    }
                }
                return new WebSocketClient(clientId, clientAddress, userAgent);
            }).collect(Collectors.toSet()));
        } catch (Exception t) {
            log.warn("Could not notify clients listeners", t);
        }
    }
}
