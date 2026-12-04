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

package bisq.wallet;

import bisq.common.logging.LogSetup;
import bisq.wallet.protobuf.GetSeedWordsRequest;
import bisq.wallet.protobuf.GetSeedWordsResponse;
import bisq.wallet.protobuf.OpenOrCreateWalletRequest;
import bisq.wallet.protobuf.OpenOrCreateWalletResponse;
import bisq.wallet.protobuf.WalletGrpc;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.FileAppender;
import ch.qos.logback.core.read.ListAppender;
import com.google.common.io.BaseEncoding;
import io.grpc.Grpc;
import io.grpc.InsecureServerCredentials;
import io.grpc.Server;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WalletGrpcWireLoggingTest {
    private static final String PASSWORD = "Wire-Pa55word-7d3f";
    private static final String SEED_WORD = "zebrawireword";

    @TempDir
    Path tempDir;

    private Server server;
    private WalletGrpcClient client;
    private ListAppender<ILoggingEvent> appender;

    @AfterEach
    void tearDown() throws Exception {
        if (client != null) {
            client.shutdown().join();
        }
        if (server != null) {
            server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
        }
        Logger root = rootLogger();
        if (appender != null) {
            root.detachAppender(appender);
        }
        // Windows cannot delete the temporary directory while the log file in it is still open
        List<FileAppender<ILoggingEvent>> fileAppenders = new ArrayList<>();
        root.iteratorForAppenders().forEachRemaining(candidate -> {
            if (candidate instanceof FileAppender<ILoggingEvent> fileAppender
                    && Path.of(fileAppender.getFile()).startsWith(tempDir)) {
                fileAppenders.add(fileAppender);
            }
        });
        fileAppenders.forEach(fileAppender -> {
            root.detachAppender(fileAppender);
            fileAppender.stop();
        });
        LogSetup.setLevel(Level.INFO);
    }

    @Test
    void debugLoggingDoesNotWriteThePasswordOrTheSeedWords() throws Exception {
        LogSetup.setup(tempDir.resolve("bisq").toString(), 1, "1MB", Level.DEBUG);
        LogSetup.setLevel(Level.DEBUG);
        appender = new ListAppender<>();
        appender.start();
        rootLogger().addAppender(appender);

        server = Grpc.newServerBuilderForPort(0, InsecureServerCredentials.create())
                .addService(new SeedWallet())
                .build()
                .start();
        client = new WalletGrpcClient("127.0.0.1", server.getPort());
        client.initialize().join();

        assertTrue(client.openOrCreateWallet(PASSWORD).join().getSuccess());
        assertEquals(List.of(SEED_WORD), client.getSeedWords(PASSWORD).join().getSeedWordsList());

        // Other debug lines still reach the log, so the check below does not pass on a log that records nothing
        LoggerFactory.getLogger(WalletGrpcWireLoggingTest.class).debug("debug probe");
        assertTrue(appender.list.stream().anyMatch(event -> event.getFormattedMessage().equals("debug probe")));
        String log = String.join("\n", appender.list.stream().map(this::render).toList()).toLowerCase(Locale.ROOT);
        for (String secret : List.of(PASSWORD, SEED_WORD)) {
            assertFalse(log.contains(secret.toLowerCase(Locale.ROOT)), "plain " + secret);
            assertFalse(log.contains(hex(secret)), "hex " + secret);
        }
    }

    private String render(ILoggingEvent event) {
        return event.getLoggerName() + " " + event.getFormattedMessage();
    }

    private static String hex(String secret) {
        return BaseEncoding.base16().lowerCase().encode(secret.getBytes(StandardCharsets.UTF_8));
    }

    private static Logger rootLogger() {
        return ((LoggerContext) LoggerFactory.getILoggerFactory()).getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
    }

    private static class SeedWallet extends WalletGrpc.WalletImplBase {
        @Override
        public void openOrCreateWallet(OpenOrCreateWalletRequest request,
                                       StreamObserver<OpenOrCreateWalletResponse> responseObserver) {
            responseObserver.onNext(OpenOrCreateWalletResponse.newBuilder().setSuccess(true).build());
            responseObserver.onCompleted();
        }

        @Override
        public void getSeedWords(GetSeedWordsRequest request, StreamObserver<GetSeedWordsResponse> responseObserver) {
            responseObserver.onNext(GetSeedWordsResponse.newBuilder().addSeedWords(SEED_WORD).build());
            responseObserver.onCompleted();
        }
    }
}
