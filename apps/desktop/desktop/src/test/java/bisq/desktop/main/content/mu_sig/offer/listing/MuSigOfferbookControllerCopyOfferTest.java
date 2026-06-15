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

package bisq.desktop.main.content.mu_sig.offer.listing;

import bisq.common.observable.Observable;
import bisq.desktop.ServiceProvider;
import bisq.desktop.components.overlay.Popup;
import bisq.desktop.testutil.JavaFxToolkitExtension;
import bisq.i18n.Res;
import bisq.mu_sig.MuSigService;
import bisq.network.p2p.services.data.BroadcastResult;
import bisq.offer.mu_sig.MuSigOffer;
import javafx.application.Platform;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.testfx.util.WaitForAsyncUtils;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

@ExtendWith(JavaFxToolkitExtension.class)
class MuSigOfferbookControllerCopyOfferTest {
    private final Observable<MuSigOffer> selectedMuSigOffer = new Observable<>();
    private final MuSigOffer offer = mock(MuSigOffer.class);
    private final MuSigOffer copy = mock(MuSigOffer.class);
    private MuSigService muSigService;
    private MuSigOfferbookController controller;

    @BeforeEach
    void setUp() {
        muSigService = mock(MuSigService.class);
        when(muSigService.getSelectedMuSigOffer()).thenReturn(selectedMuSigOffer);
        ServiceProvider serviceProvider = mock(ServiceProvider.class, RETURNS_DEEP_STUBS);
        when(serviceProvider.getMuSigService()).thenReturn(muSigService);

        JavaFxToolkitExtension.runOnFxThread(() -> controller = new MuSigOfferbookController(serviceProvider));
    }

    @Test
    void copyIsSelectedWhenItWasPublished() throws Exception {
        CompletableFuture<BroadcastResult> publication = new CompletableFuture<>();
        when(muSigService.cloneOffer(offer)).thenReturn(Optional.of(copy));
        when(muSigService.publishOffer(copy)).thenReturn(publication);

        confirmCopyOffer();

        verify(muSigService).publishOffer(copy);
        WaitForAsyncUtils.waitForFxEvents();
        assertNull(selectedMuSigOffer.get());

        AtomicBoolean selectedOnFxThread = new AtomicBoolean();
        selectedMuSigOffer.addObserver(selected -> {
            if (selected != null) {
                selectedOnFxThread.set(Platform.isFxApplicationThread());
            }
        });
        publication.complete(mock(BroadcastResult.class));
        WaitForAsyncUtils.waitForFxEvents();
        assertSame(copy, selectedMuSigOffer.get());
        assertTrue(selectedOnFxThread.get());
    }

    @Test
    void copyIsNotSelectedWhenPublishingFailed() throws Exception {
        CompletableFuture<BroadcastResult> publication = new CompletableFuture<>();
        when(muSigService.cloneOffer(offer)).thenReturn(Optional.of(copy));
        when(muSigService.publishOffer(copy)).thenReturn(publication);

        confirmCopyOffer();

        publication.completeExceptionally(new RuntimeException("Publishing failed"));
        WaitForAsyncUtils.waitForFxEvents();
        assertNull(selectedMuSigOffer.get());
    }

    @Test
    void userIsWarnedAndNothingIsPublishedWhenNoCopyIsCreated() throws Exception {
        when(muSigService.cloneOffer(offer)).thenReturn(Optional.empty());

        try (MockedConstruction<Popup> popups = mockPopups()) {
            controller.onCopyOffer(offer);
            confirm(popups.constructed().get(0));

            assertEquals(2, popups.constructed().size());
            Popup warning = popups.constructed().get(1);
            verify(warning).warning(Res.get("muSig.offer.listing.copyOffer.notPossible.warning"));
            verify(warning).show();
        }
        verify(muSigService, never()).publishOffer(any());
        WaitForAsyncUtils.waitForFxEvents();
        assertNull(selectedMuSigOffer.get());
    }

    private void confirmCopyOffer() {
        try (MockedConstruction<Popup> popups = mockPopups()) {
            controller.onCopyOffer(offer);
            assertEquals(1, popups.constructed().size());
            confirm(popups.constructed().get(0));
            assertEquals(1, popups.constructed().size());
        }
    }

    // Runs the action of the confirmation popup, as a click on its action button does.
    private void confirm(Popup confirmation) {
        verify(confirmation).information(Res.get("muSig.offer.listing.copyOffer.confirmation"));
        verify(confirmation).show();
        ArgumentCaptor<Runnable> action = ArgumentCaptor.forClass(Runnable.class);
        verify(confirmation).onAction(action.capture());
        action.getValue().run();
    }

    // The mocked construction applies to the thread which registers it, so the test calls the controller in its own
    // thread.
    private MockedConstruction<Popup> mockPopups() {
        return mockConstruction(Popup.class, withSettings().defaultAnswer(RETURNS_SELF));
    }
}
