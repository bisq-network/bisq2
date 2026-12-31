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

import bisq.bonded_roles.market_price.MarketPrice;
import bisq.bonded_roles.market_price.MarketPriceService;
import bisq.common.market.Market;
import bisq.common.market.MarketRepository;
import bisq.common.monetary.Fiat;
import bisq.common.monetary.PriceQuote;
import bisq.common.monetary.TradeAmount;
import bisq.offer.mu_sig.use_case.create_offer.amount.limits.TradeAmountLimitUtils.Rates;
import org.junit.jupiter.api.Test;

import java.util.Optional;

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

    // The market price service keeps prices older than MarketPrice allows. The maker rejects a take with them.
    @Test
    void validRatesAreMissingWhenTheBtcUsdPriceExpired() {
        MarketPriceService marketPriceService = mock(MarketPriceService.class);
        MarketPrice btcUsd = marketPrice(PriceQuote.fromFiatPrice(100_000, "USD"), false);
        MarketPrice btcEur = marketPrice(PriceQuote.fromFiatPrice(90_000, "EUR"), true);
        when(marketPriceService.findMarketPrice(MarketRepository.getUSDBitcoinMarket())).thenReturn(Optional.of(btcUsd));
        when(marketPriceService.findMarketPrice(eurMarket)).thenReturn(Optional.of(btcEur));

        assertTrue(TradeAmountLimitUtils.findValidRates(marketPriceService, MarketRepository.getUSDBitcoinMarket()).isEmpty());
        assertTrue(TradeAmountLimitUtils.findValidRates(marketPriceService, eurMarket).isEmpty());
    }

    @Test
    void validRatesAreMissingWhenTheFiatPriceExpired() {
        MarketPriceService marketPriceService = mock(MarketPriceService.class);
        MarketPrice btcUsd = marketPrice(PriceQuote.fromFiatPrice(100_000, "USD"), true);
        MarketPrice btcEur = marketPrice(PriceQuote.fromFiatPrice(90_000, "EUR"), false);
        when(marketPriceService.findMarketPrice(MarketRepository.getUSDBitcoinMarket())).thenReturn(Optional.of(btcUsd));
        when(marketPriceService.findMarketPrice(eurMarket)).thenReturn(Optional.of(btcEur));

        assertTrue(TradeAmountLimitUtils.findValidRates(marketPriceService, eurMarket).isEmpty());
    }

    @Test
    void validRatesOfFreshPricesArePresent() {
        MarketPriceService marketPriceService = mock(MarketPriceService.class);
        MarketPrice btcUsd = marketPrice(PriceQuote.fromFiatPrice(100_000, "USD"), true);
        MarketPrice btcEur = marketPrice(PriceQuote.fromFiatPrice(90_000, "EUR"), true);
        when(marketPriceService.findMarketPrice(MarketRepository.getUSDBitcoinMarket())).thenReturn(Optional.of(btcUsd));
        when(marketPriceService.findMarketPrice(eurMarket)).thenReturn(Optional.of(btcEur));

        Rates rates = TradeAmountLimitUtils.findValidRates(marketPriceService, eurMarket).orElseThrow();
        assertEquals(btcUsd.getPriceQuote(), rates.btcUsdPriceQuote());
        assertEquals(btcEur.getPriceQuote(), rates.btcFiatPriceQuote().orElseThrow());
    }

    private static MarketPrice marketPrice(PriceQuote priceQuote, boolean isValidDate) {
        MarketPrice marketPrice = mock(MarketPrice.class);
        when(marketPrice.getPriceQuote()).thenReturn(priceQuote);
        when(marketPrice.isValidDate()).thenReturn(isValidDate);
        return marketPrice;
    }
}
