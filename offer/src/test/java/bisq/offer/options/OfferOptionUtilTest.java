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
import bisq.account.accounts.fiat.SameBankAccountPayload;
import bisq.account.accounts.fiat.SepaAccountPayload;
import bisq.account.accounts.fiat.UserDefinedFiatAccountPayload;
import bisq.account.accounts.fiat.ZelleAccountPayload;
import bisq.account.payment_method.PaymentMethod;
import bisq.account.payment_method.fiat.FiatPaymentMethod;
import bisq.account.payment_method.fiat.FiatPaymentRail;
import bisq.common.encoding.Hex;
import bisq.common.util.ByteArrayUtils;
import bisq.security.DigestUtil;
import com.google.protobuf.Message;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class OfferOptionUtilTest {

    @Test
    void findSymmetricSecurityDepositPercentReturnsEmptyWhenCollateralOptionIsMissing() {
        assertTrue(OfferOptionUtil.findSymmetricSecurityDepositPercent(List.of()).isEmpty());
    }

    @Test
    void findSymmetricSecurityDepositPercentReturnsBuyerDepositWhenBuyerAndSellerMatch() {
        double result = OfferOptionUtil.findSymmetricSecurityDepositPercent(List.of(new CollateralOption(0.15, 0.15)))
                .orElseThrow();

        assertEquals(0.15, result);
    }

    @Test
    void findSymmetricSecurityDepositPercentThrowsWhenBuyerAndSellerDoNotMatch() {
        assertThrows(IllegalArgumentException.class,
                () -> OfferOptionUtil.findSymmetricSecurityDepositPercent(List.of(new CollateralOption(0.10, 0.15))));
    }

    @Test
    void createSaltedAccountPayloadHashUsesSerializedPayloadForHashAndOfferId() {
        byte[] serializedForHash = new byte[]{1, 2, 3, 4};
        TestAccountPayload accountPayload = new TestAccountPayload(serializedForHash);
        String offerId = "offer-123";

        byte[] result = OfferOptionUtil.createSaltedAccountPayloadHash(accountPayload, offerId);

        byte[] expected = DigestUtil.hash(ByteArrayUtils.concat(
                serializedForHash,
                offerId.getBytes(StandardCharsets.UTF_8)));
        assertArrayEquals(expected, result);
    }

    @Test
    void createSaltedAccountPayloadHashChangesWhenOfferIdChanges() {
        TestAccountPayload accountPayload = new TestAccountPayload(new byte[]{9, 8, 7});

        byte[] first = OfferOptionUtil.createSaltedAccountPayloadHash(accountPayload, "offer-1");
        byte[] second = OfferOptionUtil.createSaltedAccountPayloadHash(accountPayload, "offer-2");

        assertFalse(Arrays.equals(first, second));
    }

    @Test
    void createSaltedAccountPayloadHashChangesWhenSerializedPayloadForHashChanges() {
        String offerId = "offer-123";

        byte[] first = OfferOptionUtil.createSaltedAccountPayloadHash(
                new TestAccountPayload(new byte[]{1, 2, 3}),
                offerId);
        byte[] second = OfferOptionUtil.createSaltedAccountPayloadHash(
                new TestAccountPayload(new byte[]{1, 2, 4}),
                offerId);

        assertFalse(Arrays.equals(first, second));
    }

    @Test
    void createOfferOptionsForNewOfferIdCreatesAnAccountOptionWhichFindsTheAccountWithTheNewOfferId() {
        FiatPaymentMethod sepa = FiatPaymentMethod.fromPaymentRail(FiatPaymentRail.SEPA);
        Account<? extends PaymentMethod<?>, ?> otherAccount = account("other-account-id", sepa, new byte[]{1});
        Account<? extends PaymentMethod<?>, ?> offerAccount = account("offer-account-id", sepa, new byte[]{2});
        Set<Account<? extends PaymentMethod<?>, ?>> accounts = Set.of(otherAccount, offerAccount);
        AccountOption accountOption = accountOption(offerAccount, "offer-1");

        List<OfferOption> newOfferOptions = OfferOptionUtil.createOfferOptionsForNewOfferId(
                List.of(accountOption), accounts, "offer-1", "offer-2").orElseThrow();

        assertEquals(1, newOfferOptions.size());
        AccountOption newAccountOption = (AccountOption) newOfferOptions.get(0);
        assertEquals(Optional.of(offerAccount), OfferOptionUtil.findAccountFromSaltedAccountId(
                accounts, newAccountOption.getSaltedAccountId(), "offer-2"));
        assertArrayEquals(OfferOptionUtil.createSaltedAccountPayloadHash(offerAccount.getAccountPayload(), "offer-2"),
                newAccountOption.getSaltedAccountPayloadHash());
    }

    @Test
    void createOfferOptionsForNewOfferIdKeepsTheOtherFieldsAndTheOtherOptions() {
        FiatPaymentMethod sepa = FiatPaymentMethod.fromPaymentRail(FiatPaymentRail.SEPA);
        Account<? extends PaymentMethod<?>, ?> offerAccount = account("offer-account-id", sepa, new byte[]{2});
        AccountOption accountOption = accountOption(offerAccount, "offer-1");
        CollateralOption collateralOption = new CollateralOption(0.25, 0.25);

        List<OfferOption> newOfferOptions = OfferOptionUtil.createOfferOptionsForNewOfferId(
                List.of(accountOption, collateralOption), Set.of(offerAccount), "offer-1", "offer-2").orElseThrow();

        assertEquals(2, newOfferOptions.size());
        AccountOption newAccountOption = (AccountOption) newOfferOptions.get(0);
        assertEquals(accountOption.getPaymentMethod(), newAccountOption.getPaymentMethod());
        assertEquals(accountOption.getCountryCode(), newAccountOption.getCountryCode());
        assertEquals(accountOption.getAcceptedCountryCodes(), newAccountOption.getAcceptedCountryCodes());
        assertEquals(accountOption.getBankId(), newAccountOption.getBankId());
        assertEquals(accountOption.getAcceptedBanks(), newAccountOption.getAcceptedBanks());
        assertEquals(collateralOption, newOfferOptions.get(1));
    }

    @Test
    void createOfferOptionsForNewOfferIdReturnsEmptyWhenTheAccountOfTheOfferIsNotFound() {
        FiatPaymentMethod sepa = FiatPaymentMethod.fromPaymentRail(FiatPaymentRail.SEPA);
        Account<? extends PaymentMethod<?>, ?> removedAccount = account("removed-account-id", sepa, new byte[]{2});
        Account<? extends PaymentMethod<?>, ?> otherAccount = account("other-account-id", sepa, new byte[]{1});
        AccountOption accountOption = accountOption(removedAccount, "offer-1");

        assertTrue(OfferOptionUtil.createOfferOptionsForNewOfferId(
                List.of(accountOption, new CollateralOption(0.25, 0.25)), Set.of(otherAccount), "offer-1", "offer-2").isEmpty());
    }

    @Test
    void createOfferOptionsForNewOfferIdReturnsEmptyWhenThePayloadOfTheAccountChanged() {
        FiatPaymentMethod sepa = FiatPaymentMethod.fromPaymentRail(FiatPaymentRail.SEPA);
        Account<? extends PaymentMethod<?>, ?> accountOfTheOffer = account("offer-account-id", sepa, new byte[]{2});
        Account<? extends PaymentMethod<?>, ?> accountWithOtherPayload = account("offer-account-id", sepa, new byte[]{3});
        AccountOption accountOption = accountOption(accountOfTheOffer, "offer-1");

        assertTrue(OfferOptionUtil.createOfferOptionsForNewOfferId(
                List.of(accountOption), Set.of(accountWithOtherPayload), "offer-1", "offer-2").isEmpty());
    }

    // The Bisq 1 import can add the same account under two names.
    @Test
    void createOfferOptionsForNewOfferIdReturnsEmptyWhenTwoAccountsMatchTheOption() {
        FiatPaymentMethod sepa = FiatPaymentMethod.fromPaymentRail(FiatPaymentRail.SEPA);
        Account<? extends PaymentMethod<?>, ?> account = account("offer-account-id", sepa, new byte[]{2});
        Account<? extends PaymentMethod<?>, ?> sameAccountWithOtherName = account("offer-account-id", sepa, new byte[]{2});
        AccountOption accountOption = accountOption(account, "offer-1");

        assertTrue(OfferOptionUtil.createOfferOptionsForNewOfferId(
                List.of(accountOption), Set.of(account, sameAccountWithOtherName), "offer-1", "offer-2").isEmpty());
    }

    // The maker finds its account by the salted account ID alone. A second account with the same ID makes that lookup
    // fail, also when its payload differs.
    @Test
    void createOfferOptionsForNewOfferIdReturnsEmptyWhenAnAccountWithAnotherPayloadHasTheSameId() {
        FiatPaymentMethod sepa = FiatPaymentMethod.fromPaymentRail(FiatPaymentRail.SEPA);
        Account<? extends PaymentMethod<?>, ?> account = account("offer-account-id", sepa, new byte[]{2});
        Account<? extends PaymentMethod<?>, ?> accountWithOtherPayload = account("offer-account-id", sepa, new byte[]{3});
        AccountOption accountOption = accountOption(account, "offer-1");

        assertTrue(OfferOptionUtil.createOfferOptionsForNewOfferId(
                List.of(accountOption), Set.of(account, accountWithOtherPayload), "offer-1", "offer-2").isEmpty());
    }

    // The maker looks up the salted account ID among all accounts, of any payment method.
    @Test
    void createOfferOptionsForNewOfferIdReturnsEmptyWhenAnAccountOfAnotherPaymentMethodHasTheSameId() {
        Account<? extends PaymentMethod<?>, ?> account = account("offer-account-id",
                FiatPaymentMethod.fromPaymentRail(FiatPaymentRail.SEPA), new byte[]{2});
        Account<? extends PaymentMethod<?>, ?> accountOfAnotherMethod = account("offer-account-id",
                FiatPaymentMethod.fromPaymentRail(FiatPaymentRail.WISE), new byte[]{3});
        AccountOption accountOption = accountOption(account, "offer-1");

        assertTrue(OfferOptionUtil.createOfferOptionsForNewOfferId(
                List.of(accountOption), Set.of(account, accountOfAnotherMethod), "offer-1", "offer-2").isEmpty());
    }

    @Test
    void createOfferOptionsForNewOfferIdReturnsEmptyWhenTheAccountWithTheIdHasAnotherPaymentMethod() {
        Account<? extends PaymentMethod<?>, ?> account = account("offer-account-id",
                FiatPaymentMethod.fromPaymentRail(FiatPaymentRail.SEPA), new byte[]{2});
        AccountOption accountOption = accountOption(account, "offer-1");
        Account<? extends PaymentMethod<?>, ?> sameIdOtherMethod = account("offer-account-id",
                FiatPaymentMethod.fromPaymentRail(FiatPaymentRail.WISE), new byte[]{2});

        assertTrue(OfferOptionUtil.createOfferOptionsForNewOfferId(
                List.of(accountOption), Set.of(sameIdOtherMethod), "offer-1", "offer-2").isEmpty());
    }

    private static AccountOption accountOption(Account<? extends PaymentMethod<?>, ?> account, String offerId) {
        return new AccountOption(account.getPaymentMethod(),
                OfferOptionUtil.createdSaltedAccountId(account.getId(), offerId),
                Optional.of("DE"),
                List.of("DE", "FR"),
                Optional.of("bank-id"),
                List.of("bank-1", "bank-2"),
                OfferOptionUtil.createSaltedAccountPayloadHash(account.getAccountPayload(), offerId));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Account<? extends PaymentMethod<?>, ?> account(String id,
                                                                  PaymentMethod<?> paymentMethod,
                                                                  byte[] serializedPayloadForHash) {
        AccountPayload accountPayload = mock(AccountPayload.class);
        when(accountPayload.serializeForHash()).thenReturn(serializedPayloadForHash);
        Account account = mock(Account.class);
        when(account.getId()).thenReturn(id);
        when(account.getPaymentMethod()).thenReturn(paymentMethod);
        when(account.getAccountPayload()).thenReturn(accountPayload);
        return account;
    }

    private static final class TestAccountPayload extends AccountPayload<PaymentMethod<?>> {
        private final byte[] serializedForHash;

        private TestAccountPayload(byte[] serializedForHash) {
            super("test-account-id", new byte[32]);
            this.serializedForHash = serializedForHash;
        }

        @Override
        public byte[] serializeForHash() {
            return serializedForHash;
        }

        @Override
        public Message.Builder getBuilder(boolean serializeForHash) {
            throw new UnsupportedOperationException("Not required for this test");
        }

        @Override
        public byte[] getBisq1CompatibleFingerprint() {
            throw new UnsupportedOperationException("Not required for this test");
        }

        @Override
        protected byte[] getBisq2Fingerprint() {
            throw new UnsupportedOperationException("Not required for this test");
        }

        @Override
        public PaymentMethod<?> getPaymentMethod() {
            throw new UnsupportedOperationException("Not required for this test");
        }

        @Override
        public String getAccountDataDisplayString() {
            throw new UnsupportedOperationException("Not required for this test");
        }
    }

    @Test
    void createAccountOptionSaltsTheAccountIdAndHashesThePayloadWithTheOfferId() {
        SepaAccountPayload payload = new SepaAccountPayload("payload-1", "Alice",
                "DE89370400440532013000", "DEUTDEFF", "DE", List.of("DE", "FR"));
        PaymentMethod<?> paymentMethod = FiatPaymentMethod.fromPaymentRail(FiatPaymentRail.SEPA);
        Account<?, ?> account = accountOf("account-1", paymentMethod, payload);

        AccountOption option = OfferOptionUtil.createAccountOption(account, "offer-1");

        assertEquals(paymentMethod, option.getPaymentMethod());
        assertEquals(Hex.encode(DigestUtil.hash("account-1offer-1".getBytes(StandardCharsets.UTF_8))),
                option.getSaltedAccountId());
        assertArrayEquals(DigestUtil.hash(ByteArrayUtils.concat(payload.serializeForHash(),
                        "offer-1".getBytes(StandardCharsets.UTF_8))),
                option.getSaltedAccountPayloadHash());
        assertEquals(Optional.of("DE"), option.getCountryCode());
        assertEquals(List.of("DE", "FR"), option.getAcceptedCountryCodes());
        assertTrue(option.getBankId().isEmpty());
        assertTrue(option.getAcceptedBanks().isEmpty());
    }

    @Test
    void createAccountOptionCarriesTheCountryOfASingleCountryRail() {
        ZelleAccountPayload payload = new ZelleAccountPayload("payload-2", "Alice", "alice@example.com");
        Account<?, ?> account = accountOf("account-2",
                FiatPaymentMethod.fromPaymentRail(FiatPaymentRail.ZELLE), payload);

        AccountOption option = OfferOptionUtil.createAccountOption(account, "offer-1");

        assertEquals(Optional.of("US"), option.getCountryCode());
        assertEquals(List.of("US"), option.getAcceptedCountryCodes());
        assertTrue(option.getBankId().isEmpty());
        assertTrue(option.getAcceptedBanks().isEmpty());
    }

    @Test
    void createAccountOptionLeavesCountryAndBankDataEmptyForPayloadsWithoutThem() {
        UserDefinedFiatAccountPayload payload = new UserDefinedFiatAccountPayload("payload-4", "custom data");
        Account<?, ?> account = accountOf("account-4", FiatPaymentMethod.fromCustomName("Custom"), payload);

        AccountOption option = OfferOptionUtil.createAccountOption(account, "offer-1");

        assertTrue(option.getCountryCode().isEmpty());
        assertTrue(option.getAcceptedCountryCodes().isEmpty());
        assertTrue(option.getBankId().isEmpty());
        assertTrue(option.getAcceptedBanks().isEmpty());
    }

    @Test
    void createAccountOptionCarriesTheBankOfASameBankAccount() {
        SameBankAccountPayload payload = new SameBankAccountPayload("payload-5", "CA", "CAD",
                Optional.of("Alice"), Optional.empty(), Optional.of("Royal Bank of Canada"), Optional.of("003"),
                Optional.of("00012"), "12345678", Optional.empty(), Optional.empty());
        Account<?, ?> account = accountOf("account-5",
                FiatPaymentMethod.fromPaymentRail(FiatPaymentRail.SAME_BANK), payload);

        AccountOption option = OfferOptionUtil.createAccountOption(account, "offer-1");

        assertEquals(Optional.of("CA"), option.getCountryCode());
        assertEquals(Optional.of("003"), option.getBankId());
        assertEquals(List.of("003"), option.getAcceptedBanks());
    }

    @Test
    void createAccountOptionSaltsDifferentlyPerOffer() {
        ZelleAccountPayload payload = new ZelleAccountPayload("payload-3", "Alice", "alice@example.com");
        Account<?, ?> account = accountOf("account-3",
                FiatPaymentMethod.fromPaymentRail(FiatPaymentRail.ZELLE), payload);

        AccountOption first = OfferOptionUtil.createAccountOption(account, "offer-1");
        AccountOption second = OfferOptionUtil.createAccountOption(account, "offer-2");

        assertNotEquals(first.getSaltedAccountId(), second.getSaltedAccountId());
        assertFalse(Arrays.equals(first.getSaltedAccountPayloadHash(), second.getSaltedAccountPayloadHash()));
    }

    private static Account<?, ?> accountOf(String id, PaymentMethod<?> paymentMethod, AccountPayload<?> payload) {
        Account account = mock(Account.class);
        when(account.getId()).thenReturn(id);
        when(account.getPaymentMethod()).thenReturn(paymentMethod);
        when(account.getAccountPayload()).thenReturn(payload);
        return account;
    }
}
