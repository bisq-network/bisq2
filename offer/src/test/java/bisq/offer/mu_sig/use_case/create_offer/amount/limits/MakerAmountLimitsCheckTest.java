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
        PriceQuote firstRead = PriceQuote.fromFiatPrice(95_000, "USD");
        PriceQuote laterRead = PriceQuote.fromFiatPrice(100_000, "USD");
        MarketPrice laterMarketPrice = mock(MarketPrice.class);
        when(laterMarketPrice.getPriceQuote()).thenReturn(laterRead);
        when(marketPriceService.findMarketPriceQuote(USD_MARKET)).thenReturn(Optional.of(firstRead), Optional.of(laterRead));
        when(marketPriceService.findMarketPrice(USD_MARKET)).thenReturn(Optional.of(laterMarketPrice));

        assertEquals(Optional.of(true),
                MakerAmountLimitsCheck.isAmountWithinLimits(offer(Direction.BUY, new BaseSideFixedAmountSpec(4_100_000)),
                        marketPriceService), "0.041 BTC are worth 3,895 USD at 95,000 USD");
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
        MarketPrice marketPrice = mock(MarketPrice.class);
        when(marketPrice.getPriceQuote()).thenReturn(priceQuote);
        when(marketPriceService.findMarketPriceQuote(USD_MARKET)).thenReturn(Optional.of(priceQuote));
        when(marketPriceService.findMarketPrice(USD_MARKET)).thenReturn(Optional.of(marketPrice));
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
