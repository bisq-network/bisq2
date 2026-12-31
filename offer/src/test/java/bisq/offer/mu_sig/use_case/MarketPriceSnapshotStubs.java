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

package bisq.offer.mu_sig.use_case;

import bisq.bonded_roles.market_price.MarketPrice;
import bisq.bonded_roles.market_price.MarketPriceProviderInfo;
import bisq.bonded_roles.market_price.MarketPriceService;
import bisq.common.market.Market;
import bisq.common.market.MarketRepository;
import bisq.common.monetary.PriceQuote;

import java.util.HashMap;
import java.util.Map;

import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

public final class MarketPriceSnapshotStubs {
    private static final MarketPriceProviderInfo PROVIDER_INFO = mock(MarketPriceProviderInfo.class);

    private MarketPriceSnapshotStubs() {
    }

    /**
     * Lets a mocked {@link MarketPriceService} answer {@link MarketPriceService#getMarketPriceSnapshot()} from its
     * {@link MarketPriceService#findMarketPriceQuote(Market)} stubs. Each call of the snapshot reads the stub of each
     * market once, so a test which changes a quote on every read gets one quote per market and snapshot. A test which
     * stubs the snapshot itself afterwards must use {@code doReturn}, because {@code when} would call this answer.
     */
    public static void deriveSnapshotFromQuoteStubs(MarketPriceService marketPriceService) {
        doAnswer(invocation -> {
            long now = System.currentTimeMillis();
            Map<Market, MarketPrice> snapshot = new HashMap<>();
            MarketRepository.getAllMarkets().forEach(market ->
                    marketPriceService.findMarketPriceQuote(market).ifPresent(quote ->
                            snapshot.put(market, new MarketPrice(quote, now, PROVIDER_INFO))));
            return Map.copyOf(snapshot);
        }).when(marketPriceService).getMarketPriceSnapshot();
    }

    public static MarketPrice marketPrice(PriceQuote priceQuote) {
        return new MarketPrice(priceQuote, System.currentTimeMillis(), PROVIDER_INFO);
    }
}
