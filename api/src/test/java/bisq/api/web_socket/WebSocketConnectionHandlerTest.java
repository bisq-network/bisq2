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

import bisq.api.access.filter.Attributes;
import bisq.api.web_socket.rest_api_proxy.WebSocketRestApiService;
import bisq.api.web_socket.subscription.SubscriptionService;
import jakarta.servlet.http.HttpServletRequest;
import org.glassfish.grizzly.websockets.DefaultWebSocket;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WebSocketConnectionHandlerTest {
    private static final String REVOKED_CLIENT_ID = "revoked-client";

    /** Exposes the framework's socket registry, which is protected on WebSocketApplication. */
    private static class TestableHandler extends WebSocketConnectionHandler {
        TestableHandler(SubscriptionService subscriptionService,
                        WebSocketRestApiService restApiService,
                        Predicate<String> clientAuthorizedCheck,
                        Predicate<String> sessionValidCheck) {
            super(subscriptionService, restApiService, clientAuthorizedCheck, sessionValidCheck);
        }

        boolean isRegistered(DefaultWebSocket webSocket) {
            return getWebSockets().contains(webSocket);
        }
    }

    private Set<String> authorizedClientIds;
    private Set<String> validSessionIds;
    private SubscriptionService subscriptionService;
    private WebSocketRestApiService webSocketRestApiService;
    private TestableHandler handler;

    @BeforeEach
    void setUp() {
        subscriptionService = mock(SubscriptionService.class);
        webSocketRestApiService = mock(WebSocketRestApiService.class);
        authorizedClientIds = ConcurrentHashMap.newKeySet();
        authorizedClientIds.add(REVOKED_CLIENT_ID);
        authorizedClientIds.add("other-client");
        authorizedClientIds.add("live-client");
        validSessionIds = ConcurrentHashMap.newKeySet();
        handler = new TestableHandler(subscriptionService, webSocketRestApiService, authorizedClientIds::contains,
                validSessionIds::contains);
    }

    @AfterEach
    void tearDown() {
        handler.shutdown();
    }

    /** A connection as the session filter leaves it: the session which authenticated the handshake is recorded. */
    private DefaultWebSocket connectWithSession(String clientId, String sessionId) {
        validSessionIds.add(sessionId);
        DefaultWebSocket webSocket = mock(DefaultWebSocket.class, RETURNS_DEEP_STUBS);
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute(Attributes.CLIENT_ID)).thenReturn(clientId);
        when(request.getAttribute(Attributes.SESSION_ID)).thenReturn(sessionId);
        when(webSocket.getUpgradeRequest()).thenReturn(request);
        handler.onConnect(webSocket);
        return webSocket;
    }

    /** Mirrors a real revocation: the grant goes first, then the live sockets are dropped. */
    private void revoke(String clientId) {
        authorizedClientIds.remove(clientId);
        handler.disconnectClient(clientId);
    }

    private DefaultWebSocket connect(String clientId) {
        return connect(handler, clientId);
    }

    private DefaultWebSocket connect(TestableHandler target, String clientId) {
        DefaultWebSocket webSocket = mock(DefaultWebSocket.class, RETURNS_DEEP_STUBS);
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute(Attributes.CLIENT_ID)).thenReturn(clientId);
        when(webSocket.getUpgradeRequest()).thenReturn(request);
        target.onConnect(webSocket);
        return webSocket;
    }

    @Test
    void aFailingCloseDoesNotLeaveOtherSocketsOfTheClientConnected() {
        DefaultWebSocket failing = connect(REVOKED_CLIENT_ID);
        DefaultWebSocket closing = connect(REVOKED_CLIENT_ID);
        DefaultWebSocket otherClient = connect("other-client");
        doThrow(new RuntimeException("close failed")).when(failing).close();

        handler.disconnectClient(REVOKED_CLIENT_ID);

        verify(failing).close();
        verify(closing).close();
        assertFalse(handler.isRegistered(failing));
        assertFalse(handler.isRegistered(closing));
        assertTrue(handler.isRegistered(otherClient));
    }

    @Test
    void aSocketThatFailedToCloseIsUnsubscribedAndDeregistered() {
        // The close cannot be forced, so the socket may stay alive. Dropping its subscriptions is
        // what actually stops data reaching the revoked client, since subscribing carries no
        // permission check of its own.
        DefaultWebSocket failing = connect(REVOKED_CLIENT_ID);
        doThrow(new RuntimeException("close failed")).when(failing).close();

        handler.disconnectClient(REVOKED_CLIENT_ID);

        verify(subscriptionService).onConnectionClosed(failing);
        assertFalse(handler.isRegistered(failing));
    }

    @Test
    void aSocketThatFailedToCloseCannotProcessMessages() {
        DefaultWebSocket failing = connect(REVOKED_CLIENT_ID);
        doThrow(new RuntimeException("close failed")).when(failing).close();
        handler.disconnectClient(REVOKED_CLIENT_ID);

        handler.onMessage(failing, "{\"anything\":true}");

        // Verified over a window: the dispatch this guards is asynchronous, so asserting never()
        // straight away passes whether or not the guard is there.
        verify(subscriptionService, after(500).never()).canHandle(anyString());
        verify(subscriptionService, never()).onMessage(anyString(), any());
        verify(webSocketRestApiService, never()).onMessage(anyString(), any());
    }

    @Test
    void aConnectedSocketStillProcessesMessages() {
        DefaultWebSocket webSocket = connect("live-client");
        when(subscriptionService.canHandle(anyString())).thenReturn(true);

        handler.onMessage(webSocket, "{\"anything\":true}");

        verify(subscriptionService, timeout(5000)).onMessage(anyString(), any());
    }

    @Test
    void aHandshakeCompletingAfterTheRevocationDoesNotStayRegistered() {
        // The revocation runs while no socket of that client is registered yet, so its scan cannot
        // see the connection that is still completing its handshake.
        revoke(REVOKED_CLIENT_ID);

        DefaultWebSocket lateSocket = connect(REVOKED_CLIENT_ID);

        verify(lateSocket).close();
        assertFalse(handler.isRegistered(lateSocket));
    }

    @Test
    void aMessageFromAConnectionRejectedAtHandshakeIsNotHandled() {
        revoke(REVOKED_CLIENT_ID);
        DefaultWebSocket lateSocket = connect(REVOKED_CLIENT_ID);

        handler.onMessage(lateSocket, "{\"anything\":true}");

        verify(subscriptionService, after(500).never()).canHandle(anyString());
        verify(subscriptionService, never()).onMessage(anyString(), any());
        verify(webSocketRestApiService, never()).onMessage(anyString(), any());
    }

    @Test
    void revokingOneClientDoesNotBlockAnotherFromConnecting() {
        revoke(REVOKED_CLIENT_ID);

        DefaultWebSocket webSocket = connect("other-client");

        assertTrue(handler.isRegistered(webSocket));
    }

    @Test
    void aSocketIsDisconnectedWhenItsSessionHasEnded() {
        DefaultWebSocket ended = connectWithSession("live-client", "ended-session");
        DefaultWebSocket valid = connectWithSession("other-client", "valid-session");
        validSessionIds.remove("ended-session");

        handler.disconnectEndedSessions();

        verify(ended).close();
        verify(subscriptionService).onConnectionClosed(ended);
        assertFalse(handler.isRegistered(ended));
        verify(valid, never()).close();
        assertTrue(handler.isRegistered(valid));
    }

    @Test
    void aSocketWithoutASessionIsNotDisconnected() {
        // Without session handling the filters record no session, so there is none which could end.
        DefaultWebSocket webSocket = connect("live-client");

        handler.disconnectEndedSessions();

        verify(webSocket, never()).close();
        assertTrue(handler.isRegistered(webSocket));
    }

    @Test
    void aSocketOfAnEndedSessionThatFailedToCloseIsUnsubscribedAndDeregistered() {
        DefaultWebSocket failing = connectWithSession("live-client", "ended-session");
        DefaultWebSocket closing = connectWithSession("other-client", "other-ended-session");
        doThrow(new RuntimeException("close failed")).when(failing).close();
        validSessionIds.clear();

        handler.disconnectEndedSessions();

        verify(subscriptionService).onConnectionClosed(failing);
        assertFalse(handler.isRegistered(failing));
        verify(closing).close();
        assertFalse(handler.isRegistered(closing));
    }

    @Test
    void aSocketOfAnEndedSessionCannotProcessMessages() {
        DefaultWebSocket ended = connectWithSession("live-client", "ended-session");
        validSessionIds.remove("ended-session");
        handler.disconnectEndedSessions();

        handler.onMessage(ended, "{\"anything\":true}");

        verify(subscriptionService, after(500).never()).canHandle(anyString());
        verify(subscriptionService, never()).onMessage(anyString(), any());
        verify(webSocketRestApiService, never()).onMessage(anyString(), any());
    }

    @Test
    void queuedSubscriptionIsSkippedAfterSessionCleanup() throws InterruptedException {
        DefaultWebSocket socket = connectWithSession("live-client", "session");
        CountDownLatch dispatched = new CountDownLatch(1);
        CountDownLatch resume = new CountDownLatch(1);
        when(subscriptionService.canHandle("subscribe")).thenAnswer(invocation -> {
            dispatched.countDown();
            resume.await();
            return true;
        });

        handler.onMessage(socket, "subscribe");
        try {
            assertTrue(dispatched.await(5, TimeUnit.SECONDS));
            validSessionIds.clear();
            handler.disconnectEndedSessions();
            verify(subscriptionService).onConnectionClosed(socket);
        } finally {
            resume.countDown();
        }

        handler.executor.shutdown();
        assertTrue(handler.executor.awaitTermination(5, TimeUnit.SECONDS));
        verify(subscriptionService, never()).onMessage("subscribe", socket);
    }

    @Test
    void theInitializedHandlerDisconnectsASocketAfterItsSessionEnded() {
        handler.initialize();
        DefaultWebSocket webSocket = connectWithSession("live-client", "ended-session");
        verify(webSocket, after(1500).never()).close();

        validSessionIds.remove("ended-session");

        verify(webSocket, timeout(5000)).close();
        assertFalse(handler.isRegistered(webSocket));
    }
}
