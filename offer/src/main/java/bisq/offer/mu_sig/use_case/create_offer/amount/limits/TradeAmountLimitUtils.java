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
import bisq.common.monetary.AmountConversion;
import bisq.common.monetary.Fiat;
import bisq.common.monetary.Monetary;
import bisq.common.monetary.PriceQuote;
import bisq.common.monetary.TradeAmount;

import java.util.Map;
import java.util.Optional;

import static com.google.common.base.Preconditions.checkArgument;
import static com.google.common.base.Preconditions.checkNotNull;

public class TradeAmountLimitUtils {
    /**
     * The market-price rates one limit computation depends on, captured once so minimum and
     * maximum are derived from the same values and a vanished rate degrades softly instead of
     * throwing inside a map observer.
     */
    public record Rates(PriceQuote btcUsdPriceQuote, Optional<PriceQuote> btcFiatPriceQuote) {
    }

    public static Optional<Rates> findRates(MarketPriceService marketPriceService, Market market) {
        checkNotNull(marketPriceService, "marketPriceService must not be null");
        checkNotNull(market, "market must not be null");
        // Both prices come from one snapshot, so a concurrent update cannot give one price from before it and the
        // other from after it.
        Map<Market, MarketPrice> marketPrices = marketPriceService.getMarketPriceSnapshot();
        Market usdBitcoinMarket = MarketRepository.getUSDBitcoinMarket();
        Optional<PriceQuote> btcUsd = findPositivePriceQuote(marketPrices, usdBitcoinMarket);
        if (btcUsd.isEmpty()) {
            return Optional.empty();
        }
        if (market.isBtcFiatMarket()) {
            Optional<PriceQuote> btcFiat = findPositivePriceQuote(marketPrices, market);
            if (btcFiat.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(new Rates(btcUsd.get(), btcFiat));
        }
        return Optional.of(new Rates(btcUsd.get(), Optional.empty()));
    }

    private static Optional<PriceQuote> findPositivePriceQuote(Map<Market, MarketPrice> marketPrices, Market market) {
        return Optional.ofNullable(marketPrices.get(market))
                .map(MarketPrice::getPriceQuote)
                .filter(quote -> quote.getValue() > 0);
    }

    public static TradeAmount toTradeAmountLimit(Rates rates,
                                                 Market market,
                                                 PriceQuote priceQuote,
                                                 Fiat usdAmount) {
        checkNotNull(rates, "rates must not be null");
        checkNotNull(market, "market must not be null");
        checkNotNull(priceQuote, "priceQuote must not be null");
        checkNotNull(usdAmount, "usdAmount must not be null");
        verifyCoherent(rates, market, priceQuote);

        Monetary quoteSideAmount;
        if (market.isBtcFiatMarket()) {
            quoteSideAmount = AmountConversion.usdToFiat(rates.btcUsdPriceQuote(),
                    rates.btcFiatPriceQuote().orElseThrow(),
                    usdAmount);
        } else {
            quoteSideAmount = AmountConversion.usdToBtc(rates.btcUsdPriceQuote(), usdAmount);
        }
        Monetary baseSideAmount = priceQuote.toBaseSideMonetary(quoteSideAmount);
        return new TradeAmount(baseSideAmount, quoteSideAmount);
    }

    // The conversions only check the monetary classes, so a quote or fiat rate of another
    // market would produce a numerically valid but wrong limit.
    private static void verifyCoherent(Rates rates, Market market, PriceQuote priceQuote) {
        checkArgument(market.equals(priceQuote.getMarket()),
                "The price quote's market %s must match the market %s", priceQuote.getMarket(), market);
        if (market.isBtcFiatMarket()) {
            Market fiatRateMarket = rates.btcFiatPriceQuote()
                    .orElseThrow(() -> new IllegalArgumentException("A Bitcoin-Fiat market needs a fiat rate: " + market))
                    .getMarket();
            checkArgument(market.equals(fiatRateMarket),
                    "The fiat rate's market %s must match the market %s", fiatRateMarket, market);
        }
    }
}
