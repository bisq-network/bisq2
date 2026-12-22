/*
 * This file is part of Bisq.
 *
 * Bisq is free software: you can redistribute it and/or modify it
 * under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * Bisq is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU Affero General Public
 * License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with Bisq. If not, see <http://www.gnu.org/licenses/>.
 */

package bisq.desktop.main.content.mu_sig.offer.draft.create_offer;

import bisq.account.accounts.AccountOrigin;
import bisq.account.accounts.fiat.ZelleAccount;
import bisq.account.accounts.fiat.ZelleAccountPayload;
import bisq.account.timestamp.KeyType;
import bisq.bonded_roles.market_price.MarketPrice;
import bisq.bonded_roles.market_price.MarketPriceService;
import bisq.common.locale.LocaleRepository;
import bisq.common.market.Market;
import bisq.common.market.MarketRepository;
import bisq.common.monetary.PriceQuote;
import bisq.common.observable.Observable;
import bisq.common.observable.map.ObservableHashMap;
import bisq.desktop.CssConfig;
import bisq.desktop.ServiceProvider;
import bisq.desktop.common.Browser;
import bisq.desktop.common.Transitions;
import bisq.desktop.common.view.Navigation;
import bisq.desktop.components.controls.BisqMenuItem;
import bisq.desktop.navigation.NavigationTarget;
import bisq.desktop.overlay.OverlayController;
import bisq.desktop.testutil.DesktopUiTest;
import bisq.i18n.Res;
import bisq.mu_sig.MuSigService;
import bisq.offer.amount.spec.AmountSpec;
import bisq.offer.amount.spec.BaseSideFixedAmountSpec;
import bisq.offer.amount.spec.BaseSideRangeAmountSpec;
import bisq.offer.mu_sig.MuSigOffer;
import bisq.security.keys.KeyGeneration;
import bisq.settings.Cookie;
import bisq.settings.CookieKey;
import bisq.settings.SettingsService;
import javafx.scene.AccessibleAction;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceAccessMode;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.testfx.api.FxRobot;
import org.testfx.framework.junit5.Start;
import org.testfx.util.WaitForAsyncUtils;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Drives the real wizard with the real create offer use case. Only the services outside of it are mocked.
 */
@ResourceLock(value = "Transitions.settingsService", mode = ResourceAccessMode.READ_WRITE)
@ResourceLock(value = "Browser", mode = ResourceAccessMode.READ_WRITE)
@ResourceLock(value = "Navigation", mode = ResourceAccessMode.READ_WRITE)
@DesktopUiTest
class MuSigCreateOfferWizardRangeAmountTest {
    private static final Market MARKET = MarketRepository.getUSDBitcoinMarket();
    private static final PriceQuote PRICE = PriceQuote.fromFiatPrice(100_000, "USD");

    private final MuSigService muSigService = mock(MuSigService.class);
    private MuSigCreateOfferController controller;
    private StackPane applicationRoot;
    private Locale defaultLocale;

    @Start
    void start(Stage stage) {
        defaultLocale = LocaleRepository.getDefaultLocale();
        LocaleRepository.setDefaultLocale(Locale.US);

        SettingsService settingsService = mock(SettingsService.class);
        Cookie cookie = mock(Cookie.class);
        when(cookie.asBoolean(any())).thenReturn(Optional.empty());
        when(cookie.asBoolean(CookieKey.CREATE_MU_SIG_OFFER_IS_MIN_AMOUNT_ENABLED)).thenReturn(Optional.of(true));
        when(settingsService.getCookie()).thenReturn(cookie);
        when(settingsService.getUseAnimations()).thenReturn(new Observable<>(false));
        Transitions.setSettingsService(settingsService);
        Navigation.init(settingsService);

        ObservableHashMap<Market, MarketPrice> marketPrices = new ObservableHashMap<>();
        marketPrices.put(MARKET, mock(MarketPrice.class));
        MarketPriceService marketPriceService = mock(MarketPriceService.class);
        when(marketPriceService.getMarketPriceByCurrencyMap()).thenReturn(marketPrices);
        when(marketPriceService.findMarketPriceQuote(MARKET)).thenReturn(Optional.of(PRICE));
        when(marketPriceService.getMarketPriceQuoteOrThrow(MARKET)).thenReturn(PRICE);

        ZelleAccount account = new ZelleAccount("account-id",
                System.currentTimeMillis(),
                "Zelle account",
                new ZelleAccountPayload("payload-id", "Alice Smith", "alice@example.com"),
                KeyGeneration.generateDefaultEcKeyPair(),
                KeyType.EC,
                AccountOrigin.BISQ2_NEW);

        ServiceProvider serviceProvider = mock(ServiceProvider.class, RETURNS_DEEP_STUBS);
        when(serviceProvider.getSettingsService()).thenReturn(settingsService);
        when(serviceProvider.getBondedRolesService().getMarketPriceService()).thenReturn(marketPriceService);
        when(serviceProvider.getAccountService().findAccountsForMarket(any())).thenReturn(List.of(account));
        when(serviceProvider.getMuSigService()).thenReturn(muSigService);
        when(muSigService.createAndGetMuSigOffer(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(mock(MuSigOffer.class));

        applicationRoot = new StackPane();
        OverlayController overlayController = mock(OverlayController.class);
        when(overlayController.getApplicationRoot()).thenReturn(applicationRoot);
        try (MockedStatic<OverlayController> overlay = mockStatic(OverlayController.class);
             MockedStatic<Browser> ignored = mockStatic(Browser.class)) {
            overlay.when(OverlayController::getInstance).thenReturn(overlayController);
            controller = new MuSigCreateOfferController(serviceProvider);
        }
        controller.initWithData(new MuSigCreateOfferController.InitData(MARKET));

        applicationRoot.getChildren().add(controller.getView().getRoot());
        Scene scene = new Scene(applicationRoot);
        CssConfig.addAllCss(scene);
        stage.setScene(scene);
        stage.show();
        stage.toFront();
    }

    @AfterEach
    void tearDown(FxRobot robot) {
        robot.interact(() -> applicationRoot.getChildren().clear());
        WaitForAsyncUtils.waitForFxEvents();
        Transitions.setSettingsService(null);
        Navigation.init(null);
        LocaleRepository.setDefaultLocale(defaultLocale);
    }

    @Test
    void nextCommitsAMaxBelowTheMin(FxRobot robot) throws Exception {
        openAmountStepWithRange100To500(robot);

        type(robot, maxField(robot), "80");
        next(robot, NavigationTarget.MU_SIG_CREATE_OFFER_REVIEW_OFFER);

        assertThat(reviewedAmountSpec()).isEqualTo(usd80());
    }

    @Test
    void nextCommitsAMaxBelowTheMinWithoutAClickOnTheButton(FxRobot robot) throws Exception {
        openAmountStepWithRange100To500(robot);

        type(robot, maxField(robot), "80");
        // A click moves the focus to the button, an activation by a screen reader does not.
        robot.interact(button(robot, "action.next")::fire);
        waitForStep(NavigationTarget.MU_SIG_CREATE_OFFER_REVIEW_OFFER);

        assertThat(reviewedAmountSpec()).isEqualTo(usd80());
    }

    @Test
    void backCommitsAMaxBelowTheMin(FxRobot robot) throws Exception {
        openAmountStepWithRange100To500(robot);

        type(robot, maxField(robot), "80");
        robot.clickOn(button(robot, "action.back"));
        waitForStep(NavigationTarget.MU_SIG_CREATE_OFFER_PAYMENT_METHODS);
        next(robot, NavigationTarget.MU_SIG_CREATE_OFFER_AMOUNT_AND_PRICE);

        assertThat(minField(robot).getText()).isEqualTo("80.00");
        assertThat(maxField(robot).getText()).isEqualTo("80.00");

        next(robot, NavigationTarget.MU_SIG_CREATE_OFFER_REVIEW_OFFER);

        assertThat(reviewedAmountSpec()).isEqualTo(usd80());
    }

    @Test
    void escapeCancelsATypedMaxBelowTheMin(FxRobot robot) throws Exception {
        openAmountStepWithRange100To500(robot);

        type(robot, maxField(robot), "80");
        robot.type(KeyCode.ESCAPE);
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(maxField(robot).getText()).isEqualTo("500.00");

        next(robot, NavigationTarget.MU_SIG_CREATE_OFFER_REVIEW_OFFER);

        assertThat(reviewedAmountSpec()).isEqualTo(usd100To500());
    }

    @Test
    void undoCancelsATypedMaxBelowTheMin(FxRobot robot) throws Exception {
        openAmountStepWithRange100To500(robot);

        type(robot, maxField(robot), "80");
        robot.press(KeyCode.SHORTCUT).type(KeyCode.Z).release(KeyCode.SHORTCUT);
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(maxField(robot).getText()).isEqualTo("500.00");

        next(robot, NavigationTarget.MU_SIG_CREATE_OFFER_REVIEW_OFFER);

        assertThat(reviewedAmountSpec()).isEqualTo(usd100To500());
    }

    @Test
    void anAccessibilityEditOfTheUnfocusedMaxIsCommitted(FxRobot robot) throws Exception {
        openAmountStepWithRange100To500(robot);

        TextField maxField = maxField(robot);
        assertThat(maxField.isFocused()).isFalse();
        robot.interact(() -> maxField.executeAccessibleAction(AccessibleAction.SET_TEXT, "80"));
        WaitForAsyncUtils.waitForFxEvents();
        // Setting the whole text is a completed edit: it is committed and rendered at once.
        assertThat(maxField.getText()).isEqualTo("80.00");
        assertThat(minField(robot).getText()).isEqualTo("80.00");

        robot.interact(() -> button(robot, "action.next").executeAccessibleAction(AccessibleAction.FIRE));
        waitForStep(NavigationTarget.MU_SIG_CREATE_OFFER_REVIEW_OFFER);

        assertThat(reviewedAmountSpec()).isEqualTo(usd80());
    }

    @Test
    void aCurrencySwitchDuringAnEditRendersTheMaxInTheNewCurrency(FxRobot robot) throws Exception {
        openAmountStepWithRange100To500(robot);

        type(robot, maxField(robot), "80");
        robot.interact(() -> inputModeToggle(robot).executeAccessibleAction(AccessibleAction.FIRE));
        WaitForAsyncUtils.waitForFxEvents();

        // 500 USD at 100,000 USD/BTC; the typed 80 was below the min and never applied.
        assertThat(maxField(robot).getText()).isEqualTo("0.00500000");
    }

    // An edit which was applied live (the range stays ordered) is taken back in the domain too.
    @Test
    void escapeTakesBackAnEditWhichWasAppliedLive(FxRobot robot) throws Exception {
        openAmountStepWithRange100To500(robot);

        type(robot, maxField(robot), "300");
        robot.type(KeyCode.ESCAPE);
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(maxField(robot).getText()).isEqualTo("500.00");

        robot.interact(button(robot, "action.next")::fire);
        waitForStep(NavigationTarget.MU_SIG_CREATE_OFFER_REVIEW_OFFER);

        assertThat(reviewedAmountSpec()).isEqualTo(usd100To500());
    }

    @Test
    void undoTakesBackAnEditWhichWasAppliedLive(FxRobot robot) throws Exception {
        openAmountStepWithRange100To500(robot);

        type(robot, maxField(robot), "300");
        robot.interact(() -> maxField(robot).undo());
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(maxField(robot).getText()).isEqualTo("500.00");

        next(robot, NavigationTarget.MU_SIG_CREATE_OFFER_REVIEW_OFFER);

        assertThat(reviewedAmountSpec()).isEqualTo(usd100To500());
    }

    @Test
    void aTypedMaxAfterACurrencySwitchDuringAnEditIsBitcoin(FxRobot robot) throws Exception {
        openAmountStepWithRange100To500(robot);

        type(robot, maxField(robot), "80");
        robot.interact(() -> inputModeToggle(robot).executeAccessibleAction(AccessibleAction.FIRE));
        WaitForAsyncUtils.waitForFxEvents();
        type(robot, maxField(robot), "0.004");
        next(robot, NavigationTarget.MU_SIG_CREATE_OFFER_REVIEW_OFFER);

        assertThat(reviewedAmountSpec()).isEqualTo(new BaseSideRangeAmountSpec(100_000, 400_000));
    }

    // Undo would put back text typed in the previous currency, read in the new one.
    @Test
    void undoAfterACurrencySwitchKeepsTheMax(FxRobot robot) throws Exception {
        openAmountStepWithRange100To500(robot);

        type(robot, maxField(robot), "300");
        robot.interact(() -> inputModeToggle(robot).executeAccessibleAction(AccessibleAction.FIRE));
        WaitForAsyncUtils.waitForFxEvents();
        robot.press(KeyCode.SHORTCUT).type(KeyCode.Z).release(KeyCode.SHORTCUT);
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(maxField(robot).getText()).isEqualTo("0.00300000");

        next(robot, NavigationTarget.MU_SIG_CREATE_OFFER_REVIEW_OFFER);

        assertThat(reviewedAmountSpec()).isEqualTo(new BaseSideRangeAmountSpec(100_000, 300_000));
    }

    private void openAmountStepWithRange100To500(FxRobot robot) throws Exception {
        waitForStep(NavigationTarget.MU_SIG_CREATE_OFFER_DIRECTION_AND_MARKET);
        next(robot, NavigationTarget.MU_SIG_CREATE_OFFER_PAYMENT_METHODS);
        next(robot, NavigationTarget.MU_SIG_CREATE_OFFER_AMOUNT_AND_PRICE);
        type(robot, minField(robot), "100");
        type(robot, maxField(robot), "500");
        robot.interact(() -> minField(robot).requestFocus());
        WaitForAsyncUtils.waitForFxEvents();
        assertThat(minField(robot).getText()).isEqualTo("100.00");
        assertThat(maxField(robot).getText()).isEqualTo("500.00");
    }

    private void next(FxRobot robot, NavigationTarget expectedStep) throws Exception {
        robot.clickOn(button(robot, "action.next"));
        waitForStep(expectedStep);
    }

    private void waitForStep(NavigationTarget step) throws Exception {
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () ->
                controller.getModel().getSelectedChildTarget().get() == step && controller.getModel().getView().get() != null);
        // The amount step moves the focus to the max field on a later frame.
        WaitForAsyncUtils.waitForFxEvents();
    }

    private AmountSpec reviewedAmountSpec() {
        ArgumentCaptor<AmountSpec> amountSpec = ArgumentCaptor.forClass(AmountSpec.class);
        verify(muSigService).createAndGetMuSigOffer(any(), any(), any(), amountSpec.capture(), any(), any(), any());
        return amountSpec.getValue();
    }

    private static AmountSpec usd80() {
        return new BaseSideFixedAmountSpec(80_000);
    }

    private static AmountSpec usd100To500() {
        return new BaseSideRangeAmountSpec(100_000, 500_000);
    }

    private static BisqMenuItem inputModeToggle(FxRobot robot) {
        List<BisqMenuItem> toggles = robot.lookup(node -> node instanceof BisqMenuItem && isShown(node))
                .queryAllAs(BisqMenuItem.class).stream()
                .filter(item -> item.getText() == null || item.getText().isEmpty())
                .toList();
        assertThat(toggles).hasSize(1);
        return toggles.getFirst();
    }

    private static void type(FxRobot robot, TextField field, String text) {
        robot.interact(() -> {
            field.requestFocus();
            field.selectAll();
        });
        robot.write(text);
        WaitForAsyncUtils.waitForFxEvents();
    }

    private static Button button(FxRobot robot, String key) {
        return robot.lookup(node -> node instanceof Button button && Res.get(key).equals(button.getText())).queryButton();
    }

    private static TextField minField(FxRobot robot) {
        return amountFields(robot).getFirst();
    }

    private static TextField maxField(FxRobot robot) {
        return amountFields(robot).getLast();
    }

    private static List<TextField> amountFields(FxRobot robot) {
        List<TextField> fields = robot.lookup(".amount-input .text-field").queryAllAs(TextField.class).stream()
                .filter(MuSigCreateOfferWizardRangeAmountTest::isShown)
                .toList();
        assertThat(fields).hasSize(2);
        return fields;
    }

    private static boolean isShown(Node node) {
        for (Node n = node; n != null; n = n.getParent()) {
            if (!n.isVisible()) {
                return false;
            }
        }
        return true;
    }
}
