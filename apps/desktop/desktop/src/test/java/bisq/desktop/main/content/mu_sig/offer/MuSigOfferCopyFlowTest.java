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

package bisq.desktop.main.content.mu_sig.offer;

import bisq.desktop.components.overlay.Popup;
import bisq.desktop.testutil.JavaFxToolkitExtension;
import bisq.i18n.Res;
import bisq.mu_sig.MuSigService;
import bisq.network.p2p.services.data.BroadcastResult;
import bisq.offer.mu_sig.MuSigOffer;
import bisq.offer.mu_sig.MuSigOfferCopyException;
import bisq.user.banned.RateLimitExceededException;
import bisq.user.banned.UserProfileBannedException;
import javafx.application.Platform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.testfx.util.WaitForAsyncUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

// The mocked construction of Popup applies to the thread which registers it. Tests which expect a popup after the
// publication therefore run on the JavaFX thread, where the flow shows it.
@ExtendWith(JavaFxToolkitExtension.class)
class MuSigOfferCopyFlowTest {
    private final MuSigService muSigService = mock(MuSigService.class);
    private final MuSigOffer offer = mock(MuSigOffer.class);
    private final MuSigOffer copy = mock(MuSigOffer.class);
    private final List<MuSigOffer> published = new ArrayList<>();
    private final MuSigOfferCopyFlow copyFlow = new MuSigOfferCopyFlow(muSigService);

    @Test
    void publishedHandlerGetsTheCopyOnlyAfterItWasPublished() throws Exception {
        CompletableFuture<BroadcastResult> publication = new CompletableFuture<>();
        when(muSigService.cloneOffer(offer)).thenReturn(copy);
        when(muSigService.publishOffer(copy)).thenReturn(publication);

        JavaFxToolkitExtension.runOnFxThread(() -> {
            try (MockedConstruction<Popup> popups = mockPopups()) {
                copyFlow.confirmAndCopy(offer, published::add);
                confirm(popups.constructed().get(0));
                assertTrue(published.isEmpty());

                publication.complete(broadcastResultOfOnePeerGroup());

                assertEquals(List.of(copy), published);
                assertEquals(1, popups.constructed().size());
            }
        });
    }

    @Test
    void publishedHandlerRunsOnTheJavaFxThread() throws Exception {
        CompletableFuture<BroadcastResult> publication = new CompletableFuture<>();
        when(muSigService.cloneOffer(offer)).thenReturn(copy);
        when(muSigService.publishOffer(copy)).thenReturn(publication);
        AtomicBoolean calledOnFxThread = new AtomicBoolean();

        try (MockedConstruction<Popup> popups = mockPopups()) {
            copyFlow.confirmAndCopy(offer, published -> calledOnFxThread.set(Platform.isFxApplicationThread()));
            confirm(popups.constructed().get(0));
        }
        publication.complete(broadcastResultOfOnePeerGroup());
        WaitForAsyncUtils.waitForFxEvents();

        assertTrue(calledOnFxThread.get());
    }

    // The data store can reject the copy. Then the publication completes without an error and without a broadcast.
    @Test
    void userIsWarnedWhenTheCopyWasNotBroadcast() throws Exception {
        CompletableFuture<BroadcastResult> publication = new CompletableFuture<>();
        when(muSigService.cloneOffer(offer)).thenReturn(copy);
        when(muSigService.publishOffer(copy)).thenReturn(publication);

        JavaFxToolkitExtension.runOnFxThread(() -> {
            try (MockedConstruction<Popup> popups = mockPopups()) {
                copyFlow.confirmAndCopy(offer, published::add);
                confirm(popups.constructed().get(0));

                publication.complete(new BroadcastResult());

                assertTrue(published.isEmpty());
                verifyWarning(popups, "muSig.offer.listing.copyOffer.notPublished.warning");
            }
        });
    }

    @Test
    void userIsWarnedWhenPublishingFailed() throws Exception {
        CompletableFuture<BroadcastResult> publication = new CompletableFuture<>();
        when(muSigService.cloneOffer(offer)).thenReturn(copy);
        when(muSigService.publishOffer(copy)).thenReturn(publication);

        JavaFxToolkitExtension.runOnFxThread(() -> {
            try (MockedConstruction<Popup> popups = mockPopups()) {
                copyFlow.confirmAndCopy(offer, published::add);
                confirm(popups.constructed().get(0));

                publication.completeExceptionally(new RuntimeException("No identity found"));

                assertTrue(published.isEmpty());
                verifyWarning(popups, "muSig.offer.listing.copyOffer.notPublished.warning");
            }
        });
    }

    @ParameterizedTest
    @CsvSource({
            "NO_PUBLISHING_IDENTITY, muSig.offer.listing.copyOffer.noPublishingIdentity.warning",
            "ACCOUNT_NOT_USABLE, muSig.offer.listing.copyOffer.accountNotUsable.warning",
            "NO_MARKET_PRICE, muSig.offer.listing.copyOffer.noMarketPrice.warning",
            "AMOUNT_OUTSIDE_LIMITS, muSig.offer.listing.copyOffer.amountOutsideLimits.warning"
    })
    void userIsWarnedWithTheReasonAndNothingIsPublishedWhenNoCopyIsCreated(MuSigOfferCopyException.Reason reason,
                                                                           String warningKey) throws Exception {
        when(muSigService.cloneOffer(offer)).thenThrow(new MuSigOfferCopyException(reason, "test"));

        try (MockedConstruction<Popup> popups = mockPopups()) {
            copyFlow.confirmAndCopy(offer, published::add);
            confirm(popups.constructed().get(0));

            verifyWarning(popups, warningKey);
        }
        verify(muSigService, never()).publishOffer(any());
        assertTrue(published.isEmpty());
    }

    @Test
    void userIsWarnedWhenTheRateLimitIsExceeded() throws Exception {
        when(muSigService.cloneOffer(offer)).thenReturn(copy);
        when(muSigService.publishOffer(copy)).thenThrow(new RateLimitExceededException("profile-id"));

        try (MockedConstruction<Popup> popups = mockPopups()) {
            copyFlow.confirmAndCopy(offer, published::add);
            confirm(popups.constructed().get(0));

            verifyWarning(popups, "muSig.offer.create.rateLimitsExceeded.publish.warning");
        }
        assertTrue(published.isEmpty());
    }

    @Test
    void bannedUserGetsNoMessage() throws Exception {
        when(muSigService.cloneOffer(offer)).thenReturn(copy);
        when(muSigService.publishOffer(copy)).thenThrow(new UserProfileBannedException("profile-id"));

        try (MockedConstruction<Popup> popups = mockPopups()) {
            copyFlow.confirmAndCopy(offer, published::add);
            confirm(popups.constructed().get(0));

            assertEquals(1, popups.constructed().size());
        }
        assertTrue(published.isEmpty());
    }

    private static BroadcastResult broadcastResultOfOnePeerGroup() {
        return new BroadcastResult(List.of(new CompletableFuture<>()));
    }

    // Runs the action of the confirmation popup, as a click on its action button does.
    private static void confirm(Popup confirmation) {
        verify(confirmation).information(Res.get("muSig.offer.listing.copyOffer.confirmation"));
        verify(confirmation).show();
        ArgumentCaptor<Runnable> action = ArgumentCaptor.forClass(Runnable.class);
        verify(confirmation).onAction(action.capture());
        action.getValue().run();
    }

    private static void verifyWarning(MockedConstruction<Popup> popups, String warningKey) {
        // For a missing key Res.get returns a placeholder with the key instead of failing.
        assertFalse(Res.get(warningKey).contains(warningKey), "missing key " + warningKey);
        assertEquals(2, popups.constructed().size());
        Popup warning = popups.constructed().get(1);
        verify(warning).warning(Res.get(warningKey));
        verify(warning).show();
    }

    private static MockedConstruction<Popup> mockPopups() {
        return mockConstruction(Popup.class, withSettings().defaultAnswer(RETURNS_SELF));
    }
}
