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

import bisq.bonded_roles.market_price.MarketPriceService;
import bisq.common.market.Market;
import bisq.common.market.MarketRepository;
import bisq.common.monetary.Fiat;
import bisq.common.monetary.PriceQuote;
import bisq.common.monetary.TradeAmount;
import bisq.offer.mu_sig.use_case.create_offer.amount.limits.TradeAmountLimitUtils.Rates;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;

import static bisq.offer.mu_sig.use_case.MarketPriceSnapshotStubs.marketPrice;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class TradeAmountLimitUtilsTest {
    private final Market eurMarket = new Market("BTC", "EUR", "Bitcoin", "Euro");
    private final Fiat tenThousandUsd = Fiat.fromFaceValue(10_000, "USD");

    @Test
    void limitDerivesBothSidesFromTheCapturedRates() {
        Rates rates = new Rates(PriceQuote.fromFiatPrice(100_000, "USD"),
                Optional.of(PriceQuote.fromFiatPrice(90_000, "EUR")));
        PriceQuote resolvedQuote = PriceQuote.fromFiatPrice(90_000, "EUR");

        TradeAmount limit = TradeAmountLimitUtils.toTradeAmountLimit(rates, eurMarket, resolvedQuote, tenThousandUsd);

        assertEquals(Fiat.fromFaceValue(9_000, "EUR"), limit.getQuoteSideAmount());
        assertEquals(10_000_000L, limit.getBaseSideAmount().getValue());
    }

    @Test
    void limitFailsClosedWhenTheFiatLegOverflows() {
        // At 0.01 USD/BTC the 10,000 USD cap is 10^6 BTC; at 2 * 10^9 EUR/BTC that is 2 * 10^19
        // fiat units, beyond long range.
        Rates rates = new Rates(PriceQuote.fromFiatPrice(0.01, "USD"),
                Optional.of(PriceQuote.fromFiatPrice(2_000_000_000, "EUR")));
        PriceQuote resolvedQuote = PriceQuote.fromFiatPrice(2_000_000_000, "EUR");

        assertThrows(ArithmeticException.class,
                () -> TradeAmountLimitUtils.toTradeAmountLimit(rates, eurMarket, resolvedQuote, tenThousandUsd));
    }

    @Test
    void limitConversionsRejectAPriceQuoteOfAnotherMarket() {
        // PriceQuote conversions check only the monetary classes: a BTC/GBP quote would price a
        // BTC/EUR limit's Bitcoin side at the GBP rate.
        Rates rates = new Rates(PriceQuote.fromFiatPrice(100_000, "USD"),
                Optional.of(PriceQuote.fromFiatPrice(90_000, "EUR")));
        PriceQuote gbpQuote = PriceQuote.fromFiatPrice(80_000, "GBP");

        assertThrows(IllegalArgumentException.class,
                () -> TradeAmountLimitUtils.toTradeAmountLimit(rates, eurMarket, gbpQuote, tenThousandUsd));
    }

    @Test
    void limitConversionsRejectAFiatRateOfAnotherMarket() {
        Rates rates = new Rates(PriceQuote.fromFiatPrice(100_000, "USD"),
                Optional.of(PriceQuote.fromFiatPrice(80_000, "GBP")));
        PriceQuote eurQuote = PriceQuote.fromFiatPrice(90_000, "EUR");

        assertThrows(IllegalArgumentException.class,
                () -> TradeAmountLimitUtils.toTradeAmountLimit(rates, eurMarket, eurQuote, tenThousandUsd));
    }

    @Test
    void limitConversionsRejectAMissingFiatRateForAFiatMarket() {
        Rates rates = new Rates(PriceQuote.fromFiatPrice(100_000, "USD"), Optional.empty());
        PriceQuote eurQuote = PriceQuote.fromFiatPrice(90_000, "EUR");

        assertThrows(IllegalArgumentException.class,
                () -> TradeAmountLimitUtils.toTradeAmountLimit(rates, eurMarket, eurQuote, tenThousandUsd));
    }

    @Test
    void ratesAreReadFromOneSnapshot() {
        // Each call of the snapshot returns a later update. Both rates must come from the first snapshot, so they
        // never combine prices of two updates.
        MarketPriceService marketPriceService = mock(MarketPriceService.class);
        PriceQuote usdQuote = PriceQuote.fromFiatPrice(100_000, "USD");
        PriceQuote eurQuote = PriceQuote.fromFiatPrice(90_000, "EUR");
        when(marketPriceService.getMarketPriceSnapshot()).thenReturn(
                Map.of(MarketRepository.getUSDBitcoinMarket(), marketPrice(usdQuote),
                        eurMarket, marketPrice(eurQuote)),
                Map.of(MarketRepository.getUSDBitcoinMarket(), marketPrice(PriceQuote.fromFiatPrice(120_000, "USD")),
                        eurMarket, marketPrice(PriceQuote.fromFiatPrice(108_000, "EUR"))));
        when(marketPriceService.findMarketPriceQuote(MarketRepository.getUSDBitcoinMarket()))
                .thenReturn(Optional.of(PriceQuote.fromFiatPrice(120_000, "USD")));
        when(marketPriceService.findMarketPriceQuote(eurMarket))
                .thenReturn(Optional.of(PriceQuote.fromFiatPrice(108_000, "EUR")));

        Optional<Rates> rates = TradeAmountLimitUtils.findRates(marketPriceService, eurMarket);

        assertEquals(Optional.of(new Rates(usdQuote, Optional.of(eurQuote))), rates);
    }

    @Test
    void noRatesWhenAPriceIsMissingOrNotPositiveInTheSnapshot() {
        MarketPriceService marketPriceService = mock(MarketPriceService.class);
        when(marketPriceService.getMarketPriceSnapshot()).thenReturn(Map.of(
                MarketRepository.getUSDBitcoinMarket(), marketPrice(PriceQuote.fromFiatPrice(100_000, "USD"))));
        assertTrue(TradeAmountLimitUtils.findRates(marketPriceService, eurMarket).isEmpty());

        when(marketPriceService.getMarketPriceSnapshot()).thenReturn(Map.of(
                MarketRepository.getUSDBitcoinMarket(), marketPrice(PriceQuote.fromFiatPrice(0, "USD")),
                eurMarket, marketPrice(PriceQuote.fromFiatPrice(90_000, "EUR"))));
        assertTrue(TradeAmountLimitUtils.findRates(marketPriceService, eurMarket).isEmpty());
    }

    @Test
    void ratesOfTheUsdMarketUseItsPriceForBothLegs() {
        MarketPriceService marketPriceService = mock(MarketPriceService.class);
        PriceQuote usdQuote = PriceQuote.fromFiatPrice(100_000, "USD");
        when(marketPriceService.getMarketPriceSnapshot()).thenReturn(Map.of(
                MarketRepository.getUSDBitcoinMarket(), marketPrice(usdQuote)));

        assertEquals(Optional.of(new Rates(usdQuote, Optional.of(usdQuote))),
                TradeAmountLimitUtils.findRates(marketPriceService, MarketRepository.getUSDBitcoinMarket()));
    }

    @Test
    void ratesOfAMarketWithoutFiatHaveNoFiatRate() {
        MarketPriceService marketPriceService = mock(MarketPriceService.class);
        PriceQuote usdQuote = PriceQuote.fromFiatPrice(100_000, "USD");
        when(marketPriceService.getMarketPriceSnapshot()).thenReturn(Map.of(
                MarketRepository.getUSDBitcoinMarket(), marketPrice(usdQuote)));

        assertEquals(Optional.of(new Rates(usdQuote, Optional.empty())),
                TradeAmountLimitUtils.findRates(marketPriceService, MarketRepository.getXmrBtcMarket()));
    }
}
