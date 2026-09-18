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

package bisq.desktop.main.content.mu_sig.offer.draft.create_offer.amount_and_price;

import bisq.desktop.common.ManagedDuration;
import bisq.desktop.common.Transitions;
import bisq.desktop.common.view.View;
import javafx.event.EventHandler;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import lombok.extern.slf4j.Slf4j;
import org.fxmisc.easybind.EasyBind;
import org.fxmisc.easybind.Subscription;

import java.util.HashSet;
import java.util.Set;

@Slf4j
public class MuSigCreateOfferAmountAndPriceView extends View<VBox, MuSigCreateOfferAmountAndPriceModel, MuSigCreateOfferAmountAndPriceController> {
    private final Label headline;
    private final VBox priceOverlay, content, amountOverlay;
    private final Set<Subscription> subscriptions = new HashSet<>();
    // Routed at the step root rather than on the overlays: the overlays are siblings of the
    // content and mouse handlers move the focus around inside the step. Every key event with a
    // target inside the step passes this node before it reaches the wizard's Escape-closes
    // handler. Escape is taken in the capture phase; other keys bubble so a focused overlay
    // control handles Enter before the leftover is consumed.
    private final EventHandler<KeyEvent> overlayEscapeFilter = keyEvent -> {
        if (keyEvent.getCode() == KeyCode.ESCAPE) {
            controller.onKeyPressedWhileShowingOverlay(keyEvent);
        }
    };
    private final EventHandler<KeyEvent> overlayKeyHandler = keyEvent -> controller.onKeyPressedWhileShowingOverlay(keyEvent);

    public MuSigCreateOfferAmountAndPriceView(MuSigCreateOfferAmountAndPriceModel model,
                                              MuSigCreateOfferAmountAndPriceController controller,
                                              VBox amountSelection,
                                              VBox amountOverlay,
                                              VBox priceSelection,
                                              VBox priceOverlay) {
        super(new VBox(), model, controller);

        this.amountOverlay = amountOverlay;
        this.priceOverlay = priceOverlay;
        headline = new Label();
        headline.getStyleClass().add("bisq-text-headline-2");
        Label amountAtPriceSymbol = new Label("@");
        amountAtPriceSymbol.getStyleClass().add("amount-at-price-symbol");

        HBox amountAndPriceHBox = new HBox(20, amountSelection, amountAtPriceSymbol, priceSelection);
        amountAndPriceHBox.getStyleClass().add("amount-and-price-box");

        content = new VBox(20, headline, amountAndPriceHBox);
        content.getStyleClass().add("content-box");

        StackPane layeredContent = new StackPane(content, amountOverlay, priceOverlay);
        root.getChildren().addAll(layeredContent);
        root.getStyleClass().add("amount-and-price-step");
    }

    @Override
    protected void onViewAttached() {
        headline.setText(model.getHeadline());
        root.addEventFilter(KeyEvent.KEY_PRESSED, overlayEscapeFilter);
        root.addEventHandler(KeyEvent.KEY_PRESSED, overlayKeyHandler);

        subscriptions.add(EasyBind.subscribe(model.getIsAmountOverlayVisible(), isAmountOverlayVisible -> {
            if (isAmountOverlayVisible) {
                amountOverlay.setVisible(true);
                amountOverlay.setOpacity(1);
                Transitions.blurStrong(content, 0);
                Transitions.slideInTop(amountOverlay, 450);
                amountOverlay.requestFocus();
            } else {
                Transitions.removeEffect(content);
                if (amountOverlay.isVisible()) {
                    Transitions.fadeOut(amountOverlay, ManagedDuration.getHalfOfDefaultDurationMillis(),
                            () -> amountOverlay.setVisible(false));
                }
                // Return the focus to the wizard
                if (root.getParent() != null) {
                    root.getParent().requestFocus();
                }
            }
        }));

        subscriptions.add(EasyBind.subscribe(model.getIsPriceOverlayVisible(), isPriceOverlayVisible -> {
            if (isPriceOverlayVisible) {
                priceOverlay.setVisible(true);
                priceOverlay.setOpacity(1);
                Transitions.blurStrong(content, 0);
                Transitions.slideInTop(priceOverlay, 450);
                priceOverlay.requestFocus();
            } else {
                Transitions.removeEffect(content);
                if (priceOverlay.isVisible()) {
                    Transitions.fadeOut(priceOverlay, ManagedDuration.getHalfOfDefaultDurationMillis(),
                            () -> priceOverlay.setVisible(false));
                }
                // Return the focus to the wizard
                if (root.getParent() != null) {
                    root.getParent().requestFocus();
                }
            }
        }));
    }

    @Override
    protected void onViewDetached() {
        root.removeEventFilter(KeyEvent.KEY_PRESSED, overlayEscapeFilter);
        root.removeEventHandler(KeyEvent.KEY_PRESSED, overlayKeyHandler);
        subscriptions.forEach(Subscription::unsubscribe);
        subscriptions.clear();
    }
}
