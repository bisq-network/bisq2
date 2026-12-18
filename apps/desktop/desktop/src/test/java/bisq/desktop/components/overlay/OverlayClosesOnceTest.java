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

package bisq.desktop.components.overlay;

import bisq.common.observable.Observable;
import bisq.desktop.common.Transitions;
import bisq.desktop.testutil.JavaFxToolkitExtension;
import bisq.settings.SettingsService;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.parallel.ResourceAccessMode;
import org.junit.jupiter.api.parallel.ResourceLock;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// The buttons of an overlay stay active while its hide animation runs.
@ExtendWith(JavaFxToolkitExtension.class)
@ResourceLock(value = "Transitions.settingsService", mode = ResourceAccessMode.READ_WRITE)
class OverlayClosesOnceTest {
    private final AtomicInteger actionCalls = new AtomicInteger();
    private final AtomicInteger secondaryActionCalls = new AtomicInteger();
    private final AtomicInteger closeCalls = new AtomicInteger();

    // Hiding an overlay asks Transitions whether to animate.
    @BeforeEach
    void setUp() {
        SettingsService settingsService = mock(SettingsService.class);
        when(settingsService.getUseAnimations()).thenReturn(new Observable<>(false));
        Transitions.setSettingsService(settingsService);
    }

    @AfterEach
    void tearDown() {
        Transitions.setSettingsService(null);
    }

    @Test
    void secondClickOnTheActionButtonOfAClosingOverlayIsIgnored() {
        JavaFxToolkitExtension.runOnFxThread(() -> {
            TestOverlay overlay = overlayWithButtons();

            overlay.actionButton.fire();
            overlay.actionButton.fire();
        });

        assertEquals(1, actionCalls.get());
    }

    @Test
    void secondClickOnTheSecondaryActionButtonOfAClosingOverlayIsIgnored() {
        JavaFxToolkitExtension.runOnFxThread(() -> {
            TestOverlay overlay = overlayWithButtons();

            overlay.secondaryActionButton.fire();
            overlay.secondaryActionButton.fire();
        });

        assertEquals(1, secondaryActionCalls.get());
    }

    @Test
    void secondClickOnTheCloseButtonOfAClosingOverlayIsIgnored() {
        JavaFxToolkitExtension.runOnFxThread(() -> {
            TestOverlay overlay = overlayWithButtons();

            overlay.closeButton.fire();
            overlay.closeButton.fire();
        });

        assertEquals(1, closeCalls.get());
    }

    @Test
    void otherButtonsOfAClosingOverlayAreIgnored() {
        JavaFxToolkitExtension.runOnFxThread(() -> {
            TestOverlay overlay = overlayWithButtons();

            overlay.actionButton.fire();
            overlay.closeButton.fire();
            overlay.secondaryActionButton.fire();
        });

        assertEquals(1, actionCalls.get());
        assertEquals(0, closeCalls.get());
        assertEquals(0, secondaryActionCalls.get());
    }

    // TextInputDialog keeps the overlay open on the action and hides it in its handler after a valid input.
    @Test
    void secondClickIsIgnoredWhenTheActionHandlerHidTheOverlayItself() {
        JavaFxToolkitExtension.runOnFxThread(() -> {
            TestOverlay overlay = overlayWithButtons().doCloseOnAction(false);
            overlay.onAction(() -> {
                actionCalls.incrementAndGet();
                overlay.hide();
            });

            overlay.actionButton.fire();
            overlay.actionButton.fire();
        });

        assertEquals(1, actionCalls.get());
    }

    @Test
    void buttonsOfAnOverlayWhichWasHiddenByTheProgramAreIgnored() {
        JavaFxToolkitExtension.runOnFxThread(() -> {
            TestOverlay overlay = overlayWithButtons();

            overlay.hide();
            overlay.actionButton.fire();
            overlay.secondaryActionButton.fire();
            overlay.closeButton.fire();
        });

        assertEquals(0, actionCalls.get());
        assertEquals(0, secondaryActionCalls.get());
        assertEquals(0, closeCalls.get());
    }

    @Test
    void actionWhichKeepsTheOverlayOpenCanRunAgain() {
        JavaFxToolkitExtension.runOnFxThread(() -> {
            TestOverlay overlay = overlayWithButtons().doCloseOnAction(false);

            overlay.actionButton.fire();
            overlay.actionButton.fire();
        });

        assertEquals(2, actionCalls.get());
    }

    // Builds the buttons as show() does, without a stage.
    private TestOverlay overlayWithButtons() {
        StackPane owner = new StackPane();
        new Scene(owner);
        // Without the background effect the end of the hide animation does not ask Transitions again, after the test.
        TestOverlay overlay = new TestOverlay().owner(owner)
                .useBgEffect(false)
                .information("Message")
                .actionButtonText("Yes")
                .onAction(actionCalls::incrementAndGet)
                .secondaryActionButtonText("Other")
                .onSecondaryAction(secondaryActionCalls::incrementAndGet)
                .onClose(closeCalls::incrementAndGet);
        overlay.createGridPane();
        overlay.addButtons();
        return overlay;
    }

    // A Popup would register itself with the queue of displayed popups when it is hidden.
    private static class TestOverlay extends Overlay<TestOverlay> {
        @Override
        protected TestOverlay cast() {
            return this;
        }
    }
}
