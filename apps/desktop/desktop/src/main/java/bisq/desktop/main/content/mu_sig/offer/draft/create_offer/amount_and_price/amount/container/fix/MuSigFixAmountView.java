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

package bisq.desktop.main.content.mu_sig.offer.draft.create_offer.amount_and_price.amount.container.fix;

import bisq.desktop.common.view.View;
import bisq.desktop.components.controls.BisqMenuItem;
import bisq.desktop.main.content.mu_sig.offer.draft.amount_components.fix.MuSigFixAmountLayout;
import javafx.geometry.Pos;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

public class MuSigFixAmountView extends View<VBox, MuSigFixAmountModel, MuSigFixAmountController> {
    private final BisqMenuItem inputModeToggle;
    private final FixAmountLayoutHelper layoutHelper;

    public MuSigFixAmountView(MuSigFixAmountModel model,
                              MuSigFixAmountController controller,
                              HBox amountInput,
                              HBox passiveAmount,
                              VBox amountSlider) {
        super(new VBox(), model, controller);

        root.setAlignment(Pos.TOP_CENTER);

        layoutHelper = new FixAmountLayoutHelper(model);
        inputModeToggle = MuSigFixAmountLayout.configure(root, layoutHelper, amountInput, passiveAmount, amountSlider);
    }

    @Override
    protected void onViewAttached() {
        layoutHelper.onViewAttached();
        inputModeToggle.setOnAction(e -> controller.onToggleInputMode());
    }

    @Override
    protected void onViewDetached() {
        layoutHelper.onViewDetached();
        inputModeToggle.setOnAction(null);
    }
}
