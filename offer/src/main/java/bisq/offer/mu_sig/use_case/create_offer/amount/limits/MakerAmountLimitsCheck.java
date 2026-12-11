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

import bisq.account.payment_method.PaymentMethodSpec;
import bisq.account.payment_method.PaymentRail;
import bisq.bonded_roles.market_price.MarketPriceService;
import bisq.common.market.Market;
import bisq.common.monetary.Fiat;
import bisq.common.monetary.PriceQuote;
import bisq.common.monetary.TradeAmount;
import bisq.offer.amount.spec.AmountSpec;
import bisq.offer.amount.spec.BaseSideAmountSpec;
import bisq.offer.amount.spec.FixedAmountSpec;
import bisq.offer.amount.spec.RangeAmountSpec;
import bisq.offer.mu_sig.MuSigOffer;
import bisq.offer.price.PriceUtil;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Checks the amount of an existing offer against the limits which the create offer flow applies to its maker now
 * (docs/specifications/offer/mu-sig/create-offer.md, "Amount limits"). As in that flow, the limits in USD are
 * converted with the price of the offer.
 */
public final class MakerAmountLimitsCheck {
    private MakerAmountLimitsCheck() {
    }

    // Empty if the market price which the limits need is not available.
    public static Optional<Boolean> isAmountWithinLimits(MuSigOffer offer, MarketPriceService marketPriceService) {
        Market market = offer.getMarket();
        Optional<TradeAmountLimitUtils.Rates> rates = TradeAmountLimitUtils.findRates(marketPriceService, market);
        Optional<PriceQuote> priceQuote = PriceUtil.findQuote(marketPriceService, offer)
                .filter(quote -> quote.getValue() > 0);
        if (rates.isEmpty() || priceQuote.isEmpty()) {
            return Optional.empty();
        }

        TradeAmount minLimit = TradeAmountLimitUtils.toTradeAmountLimit(rates.get(), market, priceQuote.get(),
                AbsoluteAmountLimitsProvider.MIN_TRADE_AMOUNT_IN_USD);
        TradeAmount maxLimit = TradeAmountLimitUtils.toTradeAmountLimit(rates.get(), market, priceQuote.get(),
                getMaxLimitInUsd(offer));
        // The limits are compared on the side on which the offer stores its amount.
        AmountSpec amountSpec = offer.getAmountSpec();
        boolean isBaseSide = amountSpec instanceof BaseSideAmountSpec;
        long minLimitValue = isBaseSide ? minLimit.getBaseSideAmount().getValue() : minLimit.getQuoteSideAmount().getValue();
        long maxLimitValue = isBaseSide ? maxLimit.getBaseSideAmount().getValue() : maxLimit.getQuoteSideAmount().getValue();
        return Optional.of(getMinAmount(amountSpec) >= minLimitValue && getMaxAmount(amountSpec) <= maxLimitValue);
    }

    private static Fiat getMaxLimitInUsd(MuSigOffer offer) {
        Market market = offer.getMarket();
        List<PaymentMethodSpec<?>> paymentMethodSpecs = market.isBaseCurrencyBitcoin()
                ? offer.getQuoteSidePaymentMethodSpecs()
                : offer.getBaseSidePaymentMethodSpecs();
        Fiat limit = paymentMethodSpecs.stream()
                .map(spec -> (PaymentRail) spec.getPaymentMethod().getPaymentRail())
                .map(PaymentMethodBasedAmountLimitsProvider::evaluateLimitInUsd)
                .min(Comparator.naturalOrder())
                .orElse(AbsoluteAmountLimitsProvider.MAX_TRADE_AMOUNT_IN_USD);
        // The user-specific limit applies to the buyer of Bitcoin in a Bitcoin-Fiat market.
        if (market.isBtcFiatMarket() && offer.getDirection().isBuy()) {
            Fiat userSpecificLimit = UserSpecificAmountLimitsProvider.getUserSpecificLimitInUsd();
            if (userSpecificLimit.compareTo(limit) < 0) {
                limit = userSpecificLimit;
            }
        }
        return limit;
    }

    private static long getMinAmount(AmountSpec amountSpec) {
        if (amountSpec instanceof RangeAmountSpec rangeAmountSpec) {
            return rangeAmountSpec.getMinAmount();
        }
        return ((FixedAmountSpec) amountSpec).getAmount();
    }

    private static long getMaxAmount(AmountSpec amountSpec) {
        if (amountSpec instanceof RangeAmountSpec rangeAmountSpec) {
            return rangeAmountSpec.getMaxAmount();
        }
        return ((FixedAmountSpec) amountSpec).getAmount();
    }
}
