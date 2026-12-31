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

package bisq.offer.options;

import bisq.account.accounts.Account;
import bisq.account.accounts.AccountPayload;
import bisq.account.accounts.util.AccountUtils;
import bisq.account.payment_method.PaymentMethod;
import bisq.common.encoding.Hex;
import bisq.common.util.ByteArrayUtils;
import bisq.security.DigestUtil;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static com.google.common.base.Preconditions.checkArgument;

public class OfferOptionUtil {
    public static List<OfferOption> fromTradeTermsAndReputationScore(String makersTradeTerms,
                                                                     long requiredTotalReputationScore) {
        List<OfferOption> offerOptions = new ArrayList<>();
        if (makersTradeTerms != null && !makersTradeTerms.isEmpty()) {
            offerOptions.add(new TradeTermsOption(makersTradeTerms));
        }
        if (requiredTotalReputationScore > 0) {
            offerOptions.add(new ReputationOption(requiredTotalReputationScore));
        }
        return offerOptions;
    }

    public static List<OfferOption> fromTradeTerms(String makersTradeTerms) {
        List<OfferOption> offerOptions = new ArrayList<>();
        if (makersTradeTerms != null && !makersTradeTerms.isEmpty()) {
            offerOptions.add(new TradeTermsOption(makersTradeTerms));
        }
        return offerOptions;
    }

    public static Optional<TradeTermsOption> findTradeTermsOption(Collection<OfferOption> offerOptions) {
        return offerOptions.stream()
                .filter(TradeTermsOption.class::isInstance)
                .map(TradeTermsOption.class::cast)
                .findAny();
    }

    public static Optional<ReputationOption> findReputationOption(Collection<OfferOption> offerOptions) {
        return offerOptions.stream()
                .filter(ReputationOption.class::isInstance)
                .map(ReputationOption.class::cast)
                .findAny();
    }

    public static Optional<CollateralOption> findCollateralOption(Collection<OfferOption> offerOptions) {
        return offerOptions.stream()
                .filter(CollateralOption.class::isInstance)
                .map(CollateralOption.class::cast)
                .findAny();
    }

    // DEFAULT_BUYER_SECURITY_DEPOSIT and DEFAULT_SELLER_SECURITY_DEPOSIT are the same
    public static Optional<Double> findSymmetricSecurityDepositPercent(Collection<OfferOption> offerOptions) {
        return findCollateralOption(offerOptions)
                .map(collateralOption -> {
                    checkArgument(Double.compare(collateralOption.getSellerSecurityDeposit(),
                                    collateralOption.getBuyerSecurityDeposit()) == 0,
                            "SellerSecurityDeposit and BuyerSecurityDeposit are expected to be equal");
                    return collateralOption.getBuyerSecurityDeposit();
                });
    }

    public static Optional<FiatPaymentOption> findFiatPaymentOption(Collection<OfferOption> offerOptions) {
        return offerOptions.stream()
                .filter(FiatPaymentOption.class::isInstance)
                .map(FiatPaymentOption.class::cast)
                .findAny();
    }

    public static Optional<FeeOption> findFeeOption(Collection<OfferOption> offerOptions) {
        return offerOptions.stream()
                .filter(FeeOption.class::isInstance)
                .map(FeeOption.class::cast)
                .findAny();
    }

    public static Optional<String> findMakersTradeTerms(Collection<OfferOption> offerOptions) {
        return OfferOptionUtil.findTradeTermsOption(offerOptions).stream().findAny()
                .map(TradeTermsOption::getMakersTradeTerms);
    }

    public static Set<AccountOption> findAccountOptions(Collection<OfferOption> offerOptions) {
        return offerOptions.stream()
                .filter(AccountOption.class::isInstance)
                .map(AccountOption.class::cast)
                .collect(Collectors.toSet());
    }

    // The option carries what a taker needs to check compatibility (country and bank data), the
    // salted account id with which the maker finds the account when the offer is taken, and the
    // salted hash of the account payload to which the offer commits. The account id is not part
    // of the offer.
    public static AccountOption createAccountOption(Account<?, ?> account, String offerId) {
        AccountPayload<?> accountPayload = account.getAccountPayload();
        return new AccountOption(account.getPaymentMethod(),
                createdSaltedAccountId(account.getId(), offerId),
                AccountUtils.getCountryCode(accountPayload),
                AccountUtils.getAcceptedCountryCodes(accountPayload),
                AccountUtils.getBankId(accountPayload),
                AccountUtils.getAcceptedBanks(accountPayload),
                createSaltedAccountPayloadHash(accountPayload, offerId));
    }

    // Account ID stays private to user. We use offerId for hashing so that it's always a new string in each offer.
    // The account ID is added to the offer so that maker knows which account was assigned once a taker takes the offer.
    public static String createdSaltedAccountId(String accountId, String offerId) {
        String input = accountId + offerId;
        byte[] hash = DigestUtil.hash(input.getBytes(StandardCharsets.UTF_8));
        return Hex.encode(hash);
    }

    public static byte[] createSaltedAccountPayloadHash(AccountPayload<?> accountPayload, String offerId) {
        return DigestUtil.hash(ByteArrayUtils.concat(
                accountPayload.serializeForHash(),
                offerId.getBytes(StandardCharsets.UTF_8)));
    }

    // The salted account ID and the salted account payload hash of an AccountOption depend on the offer ID. An offer
    // with another ID needs AccountOptions which were created for that ID, otherwise the maker does not find the
    // account when the offer is taken. Returns an empty Optional unless each AccountOption of the given offer matches
    // exactly one account by its salted account ID, and that account by its payment method and its salted account
    // payload hash.
    public static Optional<List<OfferOption>> createOfferOptionsForNewOfferId(Collection<? extends OfferOption> offerOptions,
                                                                             Collection<Account<? extends PaymentMethod<?>, ?>> accounts,
                                                                             String offerId,
                                                                             String newOfferId) {
        List<OfferOption> newOfferOptions = new ArrayList<>();
        for (OfferOption offerOption : offerOptions) {
            if (offerOption instanceof AccountOption accountOption) {
                // Accounts with the same ID can exist, for example after an import under two names. The maker finds
                // its account by the salted account ID alone, among the accounts of all payment methods, when the
                // offer is taken, and cannot resolve such an account. So we count the same way before we look at the
                // payment method and the payload, and do not pick one of them.
                List<Account<? extends PaymentMethod<?>, ?>> matchingAccounts = accounts.stream()
                        .filter(account -> accountOption.getSaltedAccountId().equals(createdSaltedAccountId(account.getId(), offerId)))
                        .toList();
                if (matchingAccounts.size() != 1) {
                    return Optional.empty();
                }
                Account<? extends PaymentMethod<?>, ?> account = matchingAccounts.get(0);
                if (!account.getPaymentMethod().equals(accountOption.getPaymentMethod()) ||
                        !Arrays.equals(accountOption.getSaltedAccountPayloadHash(),
                                createSaltedAccountPayloadHash(account.getAccountPayload(), offerId))) {
                    return Optional.empty();
                }
                newOfferOptions.add(new AccountOption(accountOption.getPaymentMethod(),
                        createdSaltedAccountId(account.getId(), newOfferId),
                        accountOption.getCountryCode(),
                        accountOption.getAcceptedCountryCodes(),
                        accountOption.getBankId(),
                        accountOption.getAcceptedBanks(),
                        createSaltedAccountPayloadHash(account.getAccountPayload(), newOfferId)));
            } else {
                newOfferOptions.add(offerOption);
            }
        }
        return Optional.of(newOfferOptions);
    }

    public static Optional<Account<? extends PaymentMethod<?>, ?>> findAccountFromSaltedAccountId(Set<Account<? extends PaymentMethod<?>, ?>> accounts,
                                                                                                  String saltedAccountId,
                                                                                                  String offerId) {
        Set<Account<? extends PaymentMethod<?>, ?>> accountSet = accounts.stream()
                .filter(account -> saltedAccountId.equals(createdSaltedAccountId(account.getId(), offerId)))
                .collect(Collectors.toSet());
        checkArgument(accountSet.size() <= 1, "findAccountFromSaltedAccountId is expected to return 0 or 1 accounts");
        return accountSet.stream().findAny();
    }
}
