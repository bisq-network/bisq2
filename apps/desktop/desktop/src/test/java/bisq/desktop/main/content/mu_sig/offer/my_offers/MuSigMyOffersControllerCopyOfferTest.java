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

package bisq.desktop.main.content.mu_sig.offer.my_offers;

import bisq.common.observable.Observable;
import bisq.desktop.ServiceProvider;
import bisq.desktop.components.overlay.Popup;
import bisq.desktop.testutil.JavaFxToolkitExtension;
import bisq.mu_sig.MuSigService;
import bisq.network.p2p.services.data.BroadcastResult;
import bisq.offer.mu_sig.MuSigOffer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.testfx.util.WaitForAsyncUtils;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

// The copy flow itself is covered by MuSigOfferCopyFlowTest.
@ExtendWith(JavaFxToolkitExtension.class)
class MuSigMyOffersControllerCopyOfferTest {
    private final Observable<MuSigOffer> selectedMuSigOffer = new Observable<>();
    private final MuSigOffer offer = mock(MuSigOffer.class);
    private final MuSigOffer copy = mock(MuSigOffer.class);
    private MuSigService muSigService;
    private MuSigMyOffersController controller;

    @BeforeEach
    void setUp() {
        muSigService = mock(MuSigService.class);
        when(muSigService.getSelectedMuSigOffer()).thenReturn(selectedMuSigOffer);
        ServiceProvider serviceProvider = mock(ServiceProvider.class, RETURNS_DEEP_STUBS);
        when(serviceProvider.getMuSigService()).thenReturn(muSigService);

        JavaFxToolkitExtension.runOnFxThread(() -> controller = new MuSigMyOffersController(serviceProvider));
    }

    // Only the offerbook reads the selected offer. Set from here it would change the market of the offerbook at the
    // next visit.
    @Test
    void selectedOfferIsLeftAsItIsWhenTheCopyWasPublished() throws Exception {
        when(muSigService.cloneOffer(offer)).thenReturn(copy);
        when(muSigService.publishOffer(copy))
                .thenReturn(CompletableFuture.completedFuture(new BroadcastResult(List.of(new CompletableFuture<>()))));

        // The mocked construction applies to the thread which registers it, so the test calls the controller in its
        // own thread.
        try (MockedConstruction<Popup> popups = mockConstruction(Popup.class, withSettings().defaultAnswer(RETURNS_SELF))) {
            controller.onCopyOffer(offer);
            ArgumentCaptor<Runnable> action = ArgumentCaptor.forClass(Runnable.class);
            verify(popups.constructed().get(0)).onAction(action.capture());
            action.getValue().run();
        }
        WaitForAsyncUtils.waitForFxEvents();

        verify(muSigService).publishOffer(copy);
        assertNull(selectedMuSigOffer.get());
    }
}
