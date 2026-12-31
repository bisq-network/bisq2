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

package bisq.offer.mu_sig;

import bisq.account.payment_method.fiat.FiatPaymentMethod;
import bisq.account.payment_method.fiat.FiatPaymentRail;
import bisq.common.market.Market;
import bisq.common.market.MarketRepository;
import bisq.network.identity.NetworkId;
import bisq.offer.Direction;
import bisq.offer.amount.spec.QuoteSideFixedAmountSpec;
import bisq.offer.options.CollateralOption;
import bisq.offer.price.spec.FloatPriceSpec;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

public class MuSigOfferTest {

    private MuSigOffer createOffer() {
        Market market = MarketRepository.getDefaultBtcFiatMarket();
        return new MuSigOffer("source-id",
                mock(NetworkId.class),
                Direction.BUY,
                market,
                new QuoteSideFixedAmountSpec(1_000_000),
                new FloatPriceSpec(0.02),
                List.of(FiatPaymentMethod.fromPaymentRail(FiatPaymentRail.ACH_TRANSFER)),
                List.of(new CollateralOption(0.25, 0.25)),
                "1.0.0");
    }

    @Test
    void cloneWithNewIdAppliesTheGivenValuesAndKeepsAllOtherTerms() {
        MuSigOffer source = createOffer();
        NetworkId newMakerNetworkId = mock(NetworkId.class);
        List<CollateralOption> newOfferOptions = List.of(new CollateralOption(0.3, 0.3));
        MuSigOffer clone = MuSigOffer.cloneWithNewId(source, "new-id", newMakerNetworkId, newOfferOptions);

        assertEquals("new-id", clone.getId());
        assertSame(newMakerNetworkId, clone.getMakerNetworkId());
        assertEquals(newOfferOptions, clone.getOfferOptions());

        assertEquals(source.getDirection(), clone.getDirection());
        assertEquals(source.getMarket(), clone.getMarket());
        assertEquals(new QuoteSideFixedAmountSpec(1_000_000), clone.getAmountSpec());
        assertEquals(new FloatPriceSpec(0.02), clone.getPriceSpec());
        assertEquals(source.getProtocolTypes(), clone.getProtocolTypes());
        assertEquals(source.getBaseSidePaymentMethodSpecs(), clone.getBaseSidePaymentMethodSpecs());
        assertEquals(source.getQuoteSidePaymentMethodSpecs(), clone.getQuoteSidePaymentMethodSpecs());
        assertEquals(source.getTradeProtocolVersion(), clone.getTradeProtocolVersion());
    }

    @Test
    void cloneWithNewIdHasTheDateOfItsCreation() {
        MuSigOffer source = createOffer();
        while (System.currentTimeMillis() == source.getDate()) {
            Thread.onSpinWait();
        }

        MuSigOffer clone = MuSigOffer.cloneWithNewId(source, "new-id", mock(NetworkId.class), source.getOfferOptions());

        assertTrue(clone.getDate() > source.getDate());
    }
}
