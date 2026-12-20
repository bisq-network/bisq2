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

package bisq.offer.mu_sig.use_case.create_offer.amount.limits;

import bisq.offer.amount.spec.QuoteSideFixedAmountSpec;
import bisq.account.payment_method.crypto.CryptoPaymentMethod;
import bisq.account.payment_method.PaymentMethod;
import bisq.account.payment_method.fiat.FiatPaymentMethod;
import bisq.account.payment_method.fiat.FiatPaymentRail;
import bisq.bonded_roles.market_price.MarketPrice;
import bisq.bonded_roles.market_price.MarketPriceService;
import bisq.common.market.Market;
import bisq.common.market.MarketRepository;
import bisq.common.monetary.PriceQuote;
import bisq.network.identity.NetworkId;
import bisq.offer.Direction;
import bisq.offer.amount.spec.AmountSpec;
import bisq.offer.amount.spec.BaseSideFixedAmountSpec;
import bisq.offer.amount.spec.QuoteSideRangeAmountSpec;
import bisq.offer.mu_sig.MuSigOffer;
import bisq.offer.options.CollateralOption;
import bisq.offer.price.spec.FixPriceSpec;
import bisq.offer.price.spec.FloatPriceSpec;
import bisq.offer.price.spec.MarketPriceSpec;
import bisq.offer.price.spec.PriceSpec;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// The offers use Wise, whose limit is 5,000 USD. The user-specific limit of a buyer of Bitcoin is 4,000 USD.
class MakerAmountLimitsCheckTest {
    private static final Market USD_MARKET = MarketRepository.getUSDBitcoinMarket();
    private static final long SATS_0_042_BTC = 4_200_000;

    private final MarketPriceService marketPriceService = mock(MarketPriceService.class);

    @Test
    void buyOfferBelowTheUserSpecificLimitIsWithinTheLimits() {
        applyMarketPrice(95_000);

        assertEquals(Optional.of(true),
                MakerAmountLimitsCheck.isAmountWithinLimits(offer(Direction.BUY, new BaseSideFixedAmountSpec(SATS_0_042_BTC)),
                        marketPriceService), "0.042 BTC are worth 3,990 USD");
    }

    @Test
    void buyOfferAboveTheUserSpecificLimitAfterAPriceRiseIsOutsideTheLimits() {
        applyMarketPrice(100_000);

        assertEquals(Optional.of(false),
                MakerAmountLimitsCheck.isAmountWithinLimits(offer(Direction.BUY, new BaseSideFixedAmountSpec(SATS_0_042_BTC)),
                        marketPriceService), "0.042 BTC are worth 4,200 USD");
    }

    @Test
    void sellOfferIsNotBoundByTheUserSpecificLimit() {
        applyMarketPrice(100_000);

        assertEquals(Optional.of(true),
                MakerAmountLimitsCheck.isAmountWithinLimits(offer(Direction.SELL, new BaseSideFixedAmountSpec(SATS_0_042_BTC)),
                        marketPriceService), "4,200 USD are below the limit of the payment method");
    }

    @Test
    void sellOfferAboveTheLimitOfItsPaymentMethodIsOutsideTheLimits() {
        applyMarketPrice(100_000);

        assertEquals(Optional.of(false),
                MakerAmountLimitsCheck.isAmountWithinLimits(offer(Direction.SELL, new BaseSideFixedAmountSpec(5_250_000)),
                        marketPriceService), "0.0525 BTC are worth 5,250 USD");
    }

    @Test
    void offerBelowTheMinimumAmountIsOutsideTheLimits() {
        applyMarketPrice(100_000);

        assertEquals(Optional.of(false),
                MakerAmountLimitsCheck.isAmountWithinLimits(offer(Direction.SELL, new BaseSideFixedAmountSpec(5_000)),
                        marketPriceService), "0.00005 BTC are worth 5 USD");
    }

    @Test
    void rangeOfferIsCheckedAtBothEnds() {
        applyMarketPrice(100_000);

        assertEquals(Optional.of(true),
                MakerAmountLimitsCheck.isAmountWithinLimits(offer(Direction.BUY, usdRange(50, 3_000)), marketPriceService));
        assertEquals(Optional.of(false),
                MakerAmountLimitsCheck.isAmountWithinLimits(offer(Direction.BUY, usdRange(50, 4_500)), marketPriceService));
        assertEquals(Optional.of(false),
                MakerAmountLimitsCheck.isAmountWithinLimits(offer(Direction.BUY, usdRange(5, 3_000)), marketPriceService));
    }

    // The create offer process converts the limits with the price of the offer. The buyer of a fixed price offer pays
    // the fixed price.
    @Test
    void fixedPriceOfferIsCheckedAtItsOwnPrice() {
        applyMarketPrice(100_000);

        assertEquals(Optional.of(true),
                MakerAmountLimitsCheck.isAmountWithinLimits(offer(Direction.BUY,
                        new BaseSideFixedAmountSpec(SATS_0_042_BTC),
                        new FixPriceSpec(PriceQuote.fromFiatPrice(95_000, "USD")),
                        FiatPaymentRail.WISE), marketPriceService), "The buyer pays 3,990 USD");

        applyMarketPrice(95_000);

        assertEquals(Optional.of(false),
                MakerAmountLimitsCheck.isAmountWithinLimits(offer(Direction.BUY,
                        new BaseSideFixedAmountSpec(SATS_0_042_BTC),
                        new FixPriceSpec(PriceQuote.fromFiatPrice(100_000, "USD")),
                        FiatPaymentRail.WISE), marketPriceService), "The buyer pays 4,200 USD");
    }

    @Test
    void floatPriceOfferIsCheckedAtItsOwnPrice() {
        applyMarketPrice(95_000);

        assertEquals(Optional.of(false),
                MakerAmountLimitsCheck.isAmountWithinLimits(offer(Direction.BUY,
                        new BaseSideFixedAmountSpec(SATS_0_042_BTC),
                        new FloatPriceSpec(0.06),
                        FiatPaymentRail.WISE), marketPriceService), "At 6 % above 95,000 USD the buyer pays 4,229 USD");
    }

    // Advanced Cash allows 10,000 USD, Wise 5,000 USD.
    @Test
    void offerWithTwoPaymentMethodsIsBoundByTheLowerLimit() {
        applyMarketPrice(100_000);

        assertEquals(Optional.of(true),
                MakerAmountLimitsCheck.isAmountWithinLimits(offer(Direction.SELL,
                        new BaseSideFixedAmountSpec(5_250_000),
                        new MarketPriceSpec(),
                        FiatPaymentRail.ADVANCED_CASH), marketPriceService));
        assertEquals(Optional.of(false),
                MakerAmountLimitsCheck.isAmountWithinLimits(offer(Direction.SELL,
                        new BaseSideFixedAmountSpec(5_250_000),
                        new MarketPriceSpec(),
                        FiatPaymentRail.ADVANCED_CASH, FiatPaymentRail.WISE), marketPriceService));
    }

    // A price update can arrive between two lookups. The limits and the price of the offer must come from one market
    // price: at 95,000 USD the limit of a buyer is 0.0421 BTC, with a second price of 100,000 USD it would be 0.04 BTC.
    @Test
    void limitsAndPriceOfTheOfferUseOneMarketPrice() {
        MarketPrice firstRead = marketPrice(PriceQuote.fromFiatPrice(95_000, "USD"), true);
        MarketPrice laterRead = marketPrice(PriceQuote.fromFiatPrice(100_000, "USD"), true);
        when(marketPriceService.findMarketPrice(USD_MARKET)).thenReturn(Optional.of(firstRead), Optional.of(laterRead));

        assertEquals(Optional.of(true),
                MakerAmountLimitsCheck.isAmountWithinLimits(offer(Direction.BUY, new BaseSideFixedAmountSpec(4_100_000)),
                        marketPriceService), "0.041 BTC are worth 3,895 USD at 95,000 USD");
    }

    // The market price service keeps prices older than 12 hours. The maker rejects a take with such a BTC/USD price.
    @Test
    void resultIsEmptyWithAnExpiredMarketPrice() {
        MarketPrice expiredPrice = marketPrice(PriceQuote.fromFiatPrice(95_000, "USD"), false);
        when(marketPriceService.findMarketPrice(USD_MARKET)).thenReturn(Optional.of(expiredPrice));

        assertEquals(Optional.empty(),
                MakerAmountLimitsCheck.isAmountWithinLimits(offer(Direction.BUY, new BaseSideFixedAmountSpec(SATS_0_042_BTC)),
                        marketPriceService));
    }

    // In a market without fiat the price of the offer is the market price of that market.
    @Test
    void resultIsEmptyWithAnExpiredPriceOfAMarketWithoutFiat() {
        Market xmrMarket = MarketRepository.getXmrBtcMarket();
        MarketPrice btcUsd = marketPrice(PriceQuote.fromFiatPrice(100_000, "USD"), true);
        MarketPrice freshXmr = marketPrice(PriceQuote.fromPrice(0.0025, "XMR", "BTC"), true);
        MarketPrice expiredXmr = marketPrice(PriceQuote.fromPrice(0.0025, "XMR", "BTC"), false);
        when(marketPriceService.findMarketPrice(USD_MARKET)).thenReturn(Optional.of(btcUsd));
        MuSigOffer offer = new MuSigOffer("offer-id",
                mock(NetworkId.class),
                Direction.SELL,
                xmrMarket,
                new QuoteSideFixedAmountSpec(1_000_000),
                new MarketPriceSpec(),
                List.of(new CryptoPaymentMethod("XMR")),
                List.of(new CollateralOption(0.25, 0.25)),
                "1.0.0");

        when(marketPriceService.findMarketPrice(xmrMarket)).thenReturn(Optional.of(freshXmr));
        assertEquals(Optional.of(true), MakerAmountLimitsCheck.isAmountWithinLimits(offer, marketPriceService),
                "0.01 BTC are worth 1,000 USD");

        when(marketPriceService.findMarketPrice(xmrMarket)).thenReturn(Optional.of(expiredXmr));
        assertEquals(Optional.empty(), MakerAmountLimitsCheck.isAmountWithinLimits(offer, marketPriceService));
    }

    // At 1 satoshi per XMR and 100,000 USD per Bitcoin, the 10,000 USD cap is 10^19 XMR base units, more than a long
    // holds. An offer of 11,000 satoshis is worth 11 USD.
    @Test
    void limitWhichDoesNotFitIntoALongDoesNotFailTheCheck() {
        Market xmrMarket = MarketRepository.getXmrBtcMarket();
        MarketPrice btcUsd = marketPrice(PriceQuote.fromFiatPrice(100_000, "USD"), true);
        MarketPrice xmrBtc = marketPrice(PriceQuote.fromPrice(0.00000001, "XMR", "BTC"), true);
        when(marketPriceService.findMarketPrice(USD_MARKET)).thenReturn(Optional.of(btcUsd));
        when(marketPriceService.findMarketPrice(xmrMarket)).thenReturn(Optional.of(xmrBtc));

        assertEquals(Optional.of(true), MakerAmountLimitsCheck.isAmountWithinLimits(
                xmrOffer(xmrMarket, new QuoteSideFixedAmountSpec(11_000)), marketPriceService));
        assertEquals(Optional.of(true), MakerAmountLimitsCheck.isAmountWithinLimits(
                xmrOffer(xmrMarket, new BaseSideFixedAmountSpec(11_000_000_000_000_000L)), marketPriceService),
                "11,000 XMR are worth 11,000 satoshis");
        assertEquals(Optional.of(false), MakerAmountLimitsCheck.isAmountWithinLimits(
                xmrOffer(xmrMarket, new QuoteSideFixedAmountSpec(20_000_000)), marketPriceService),
                "0.2 BTC are worth 20,000 USD");
    }

    @Test
    void resultIsEmptyWithoutAMarketPrice() {
        when(marketPriceService.findMarketPriceQuote(USD_MARKET)).thenReturn(Optional.empty());
        when(marketPriceService.findMarketPrice(USD_MARKET)).thenReturn(Optional.empty());

        assertEquals(Optional.empty(),
                MakerAmountLimitsCheck.isAmountWithinLimits(offer(Direction.BUY, new BaseSideFixedAmountSpec(SATS_0_042_BTC)),
                        marketPriceService));
    }

    private void applyMarketPrice(long usdPerBitcoin) {
        PriceQuote priceQuote = PriceQuote.fromFiatPrice(usdPerBitcoin, "USD");
        MarketPrice marketPrice = marketPrice(priceQuote, true);
        when(marketPriceService.findMarketPriceQuote(USD_MARKET)).thenReturn(Optional.of(priceQuote));
        when(marketPriceService.findMarketPrice(USD_MARKET)).thenReturn(Optional.of(marketPrice));
    }

    private static MuSigOffer xmrOffer(Market xmrMarket, AmountSpec amountSpec) {
        return new MuSigOffer("offer-id",
                mock(NetworkId.class),
                Direction.SELL,
                xmrMarket,
                amountSpec,
                new MarketPriceSpec(),
                List.of(new CryptoPaymentMethod("XMR")),
                List.of(new CollateralOption(0.25, 0.25)),
                "1.0.0");
    }

    private static MarketPrice marketPrice(PriceQuote priceQuote, boolean isValidDate) {
        MarketPrice marketPrice = mock(MarketPrice.class);
        when(marketPrice.getPriceQuote()).thenReturn(priceQuote);
        when(marketPrice.isValidDate()).thenReturn(isValidDate);
        return marketPrice;
    }

    // Fiat amounts have 4 decimal places.
    private static QuoteSideRangeAmountSpec usdRange(long minUsd, long maxUsd) {
        return new QuoteSideRangeAmountSpec(minUsd * 10_000, maxUsd * 10_000);
    }

    private static MuSigOffer offer(Direction direction, AmountSpec amountSpec) {
        return offer(direction, amountSpec, new MarketPriceSpec(), FiatPaymentRail.WISE);
    }

    private static MuSigOffer offer(Direction direction,
                                    AmountSpec amountSpec,
                                    PriceSpec priceSpec,
                                    FiatPaymentRail... paymentRails) {
        return new MuSigOffer("offer-id",
                mock(NetworkId.class),
                direction,
                USD_MARKET,
                amountSpec,
                priceSpec,
                Stream.of(paymentRails).<PaymentMethod<?>>map(FiatPaymentMethod::fromPaymentRail).toList(),
                List.of(new CollateralOption(0.25, 0.25)),
                "1.0.0");
    }
}
