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

package bisq.desktop.main.content.mu_sig.offer.draft.take_offer.amount;

import bisq.common.monetary.Coin;
import bisq.common.monetary.Fiat;
import bisq.common.monetary.TradeAmount;
import bisq.common.observable.Observable;
import bisq.desktop.common.Browser;
import bisq.desktop.common.Transitions;
import bisq.desktop.components.containers.WizardOverlay;
import bisq.desktop.navigation.NavigationTarget;
import bisq.desktop.testutil.JavaFxToolkitExtension;
import bisq.i18n.Res;
import bisq.offer.Direction;
import bisq.offer.mu_sig.MuSigOffer;
import bisq.offer.mu_sig.use_case.take_offer.TakeOfferUseCase;
import bisq.offer.mu_sig.use_case.take_offer.amount.TakeOfferAmountService;
import bisq.settings.SettingsService;
import javafx.event.Event;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Labeled;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.StackPane;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.parallel.ResourceAccessMode;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static bisq.desktop.testutil.JavaFxToolkitExtension.runOnFxThread;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@ResourceLock(value = "Transitions.settingsService", mode = ResourceAccessMode.READ_WRITE)
@ResourceLock(value = "Browser", mode = ResourceAccessMode.READ_WRITE)
@ExtendWith(JavaFxToolkitExtension.class)
class MuSigTakeOfferAmountLimitOverlayTest {
    private static final TradeAmount LIMIT = new TradeAmount(Coin.asBtcFromFaceValue(0.04), Fiat.fromFaceValue(4000, "USD"));

    private final Observable<Optional<TradeAmount>> userSpecificLimit = new Observable<>(Optional.of(LIMIT));
    private final Observable<Boolean> useBaseCurrencyForAmountInput = new Observable<>(false);
    private final List<Boolean> navigationButtonsVisible = new ArrayList<>();
    private final List<NavigationTarget> closedAndNavigatedTo = new ArrayList<>();
    private final List<KeyCode> keysReachingTheWizard = new ArrayList<>();

    private MuSigTakeOfferAmountController controller;
    private StackPane root;

    @BeforeEach
    void setUp() {
        TakeOfferUseCase useCase = mock(TakeOfferUseCase.class, RETURNS_DEEP_STUBS);
        TakeOfferAmountService amountService = mock(TakeOfferAmountService.class, RETURNS_DEEP_STUBS);
        when(useCase.getAmountService()).thenReturn(amountService);
        when(useCase.toInputAmount(any())).thenAnswer(invocation -> ((TradeAmount) invocation.getArgument(0)).getQuoteSideAmount());
        when(amountService.userSpecificTradeAmountLimitObservable()).thenReturn(userSpecificLimit);
        when(amountService.getUserSpecificTradeAmountLimit()).thenAnswer(invocation -> userSpecificLimit.get());
        when(amountService.useBaseCurrencyForAmountInputObservable()).thenReturn(useBaseCurrencyForAmountInput);
        MuSigOffer offer = mock(MuSigOffer.class);
        when(offer.getTakersDisplayDirection()).thenReturn(Direction.BUY);

        SettingsService settingsService = mock(SettingsService.class);
        when(settingsService.getUseAnimations()).thenReturn(new Observable<>(false));
        Transitions.setSettingsService(settingsService);

        runOnFxThread(() -> {
            // The view asks the not initialized Browser for the tooltip of the wiki link.
            try (MockedStatic<Browser> ignored = mockStatic(Browser.class)) {
                controller = new MuSigTakeOfferAmountController(useCase, navigationButtonsVisible::add, closedAndNavigatedTo::add);
            }
            controller.init(offer);
            root = controller.getView().getRoot();
            new StackPane(root).addEventHandler(KeyEvent.KEY_PRESSED, event -> keysReachingTheWizard.add(event.getCode()));
            controller.onActivate();
            controller.getView().onViewAttached();
        });
    }

    @AfterEach
    void tearDown() {
        runOnFxThread(() -> {
            controller.onDeactivate();
            controller.getView().onViewDetached();
        });
        Transitions.setSettingsService(null);
    }

    @Test
    void learnMoreOpensTheExplanationOfTheLimit() {
        runOnFxThread(() -> {
            assertThat(overlay().isVisible()).isFalse();
            Hyperlink learnMore = find(Hyperlink.class, Res.get("muSig.offer.create.amount.limitInfo.learnMore"));
            assertThat(learnMore.isVisible()).isTrue();

            learnMore.fire();

            assertThat(overlay().isVisible()).isTrue();
            assertThat(navigationButtonsVisible).last().isEqualTo(false);
            assertThat(find(Labeled.class, Res.get("muSig.offer.create.amount.limitInfo.overlay.buyer", "4000.00 USD"))).isNotNull();
            assertThat(find(Labeled.class, Res.get("muSig.offer.create.amount.limitInfo.overlay.linkToWikiText"))).isNotNull();
        });
    }

    @Test
    void escapeAndEnterOfTheOpenOverlayDoNotReachTheWizard() {
        runOnFxThread(() -> {
            find(Hyperlink.class, Res.get("muSig.offer.create.amount.limitInfo.learnMore")).fire();

            press(KeyCode.ENTER);
            assertThat(controller.getIsOverlayVisible().get()).isTrue();
            press(KeyCode.ESCAPE);
            assertThat(controller.getIsOverlayVisible().get()).isFalse();
            assertThat(navigationButtonsVisible).last().isEqualTo(true);
            assertThat(keysReachingTheWizard).isEmpty();

            press(KeyCode.ESCAPE);
            assertThat(keysReachingTheWizard).containsExactly(KeyCode.ESCAPE);
        });
    }

    @Test
    void reputationButtonLeavesTheWizard() {
        runOnFxThread(() -> {
            Button button = find(Button.class, Res.get("muSig.offer.create.amount.limitInfo.overlay.learnHowToBuildReputation"));
            assertThat(button.getParent().isVisible()).isTrue();

            button.fire();

            assertThat(closedAndNavigatedTo).containsExactly(NavigationTarget.BUILD_REPUTATION);
        });
    }

    @Test
    void noExplanationWithoutALimit() {
        runOnFxThread(() -> {
            userSpecificLimit.set(Optional.empty());

            assertThat(find(Hyperlink.class, Res.get("muSig.offer.create.amount.limitInfo.learnMore")).isVisible()).isFalse();
        });
    }

    private void press(KeyCode keyCode) {
        Event.fireEvent(root, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", keyCode, false, false, false, false));
    }

    private Node overlay() {
        return nodes(root).filter(WizardOverlay.class::isInstance).findFirst().orElseThrow();
    }

    private <T extends Labeled> T find(Class<T> type, String text) {
        return nodes(root).filter(type::isInstance).map(type::cast)
                .filter(node -> text.equals(node.getText()))
                .findFirst().orElseThrow();
    }

    private static Stream<Node> nodes(Node node) {
        return node instanceof Parent parent
                ? Stream.concat(Stream.of(node), parent.getChildrenUnmodifiable().stream().flatMap(MuSigTakeOfferAmountLimitOverlayTest::nodes))
                : Stream.of(node);
    }
}
