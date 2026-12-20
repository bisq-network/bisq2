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
import bisq.common.monetary.Monetary;
import bisq.common.monetary.PriceQuote;
import bisq.offer.amount.spec.AmountSpec;
import bisq.offer.amount.spec.BaseSideAmountSpec;
import bisq.offer.amount.spec.FixedAmountSpec;
import bisq.offer.amount.spec.RangeAmountSpec;
import bisq.offer.mu_sig.MuSigOffer;
import bisq.offer.price.PriceUtil;
import bisq.offer.price.spec.FixPriceSpec;
import bisq.offer.price.spec.FloatPriceSpec;
import bisq.offer.price.spec.PriceSpec;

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

    // Empty if a market price which the limits need is missing or older than MarketPrice allows (12 hours). The maker
    // rejects a take with such a price.
    public static Optional<Boolean> isAmountWithinLimits(MuSigOffer offer, MarketPriceService marketPriceService) {
        Market market = offer.getMarket();
        Optional<TradeAmountLimitUtils.Rates> rates = TradeAmountLimitUtils.findValidRates(marketPriceService, market);
        if (rates.isEmpty()) {
            return Optional.empty();
        }
        Optional<PriceQuote> priceQuote = findPriceQuote(offer, rates.get(), marketPriceService)
                .filter(quote -> quote.getValue() > 0);
        if (priceQuote.isEmpty()) {
            return Optional.empty();
        }

        // The limits are compared on the side on which the offer stores its amount.
        AmountSpec amountSpec = offer.getAmountSpec();
        boolean isBaseSide = amountSpec instanceof BaseSideAmountSpec;
        long minLimitValue = toLimitValue(rates.get(), market, priceQuote.get(),
                AbsoluteAmountLimitsProvider.MIN_TRADE_AMOUNT_IN_USD, isBaseSide);
        long maxLimitValue = toLimitValue(rates.get(), market, priceQuote.get(), getMaxLimitInUsd(offer), isBaseSide);
        return Optional.of(getMinAmount(amountSpec) >= minLimitValue && getMaxAmount(amountSpec) <= maxLimitValue);
    }

    // Only the compared side is converted. A limit which does not fit into a long is above every amount which an offer
    // can hold.
    private static long toLimitValue(TradeAmountLimitUtils.Rates rates,
                                     Market market,
                                     PriceQuote priceQuote,
                                     Fiat usdAmount,
                                     boolean isBaseSide) {
        try {
            Monetary quoteSideLimit = TradeAmountLimitUtils.toQuoteSideAmountLimit(rates, market, priceQuote, usdAmount);
            return isBaseSide ? priceQuote.toBaseSideMonetary(quoteSideLimit).getValue() : quoteSideLimit.getValue();
        } catch (ArithmeticException e) {
            return Long.MAX_VALUE;
        }
    }

    // In a Bitcoin-Fiat market the market price of the offer is the rate which was read for the limits. A second
    // lookup could return another price, and the limit in Bitcoin would then come from two prices.
    private static Optional<PriceQuote> findPriceQuote(MuSigOffer offer,
                                                       TradeAmountLimitUtils.Rates rates,
                                                       MarketPriceService marketPriceService) {
        PriceSpec priceSpec = offer.getPriceSpec();
        if (priceSpec instanceof FixPriceSpec fixPriceSpec) {
            return Optional.of(fixPriceSpec.getPriceQuote());
        }
        Market market = offer.getMarket();
        Optional<PriceQuote> marketPriceQuote = market.isBtcFiatMarket()
                ? rates.btcFiatPriceQuote()
                : TradeAmountLimitUtils.findValidMarketPriceQuote(marketPriceService, market);
        if (priceSpec instanceof FloatPriceSpec floatPriceSpec) {
            return marketPriceQuote.map(quote -> PriceUtil.fromMarketPriceMarkup(quote, floatPriceSpec.getPercentage()));
        }
        return marketPriceQuote;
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
