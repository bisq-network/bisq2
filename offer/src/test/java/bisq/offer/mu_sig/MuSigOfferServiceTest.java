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

import bisq.account.accounts.Account;
import bisq.account.accounts.AccountPayload;
import bisq.account.payment_method.PaymentMethod;
import bisq.account.payment_method.fiat.FiatPaymentMethod;
import bisq.account.payment_method.fiat.FiatPaymentRail;
import bisq.common.market.MarketRepository;
import bisq.identity.IdentityService;
import bisq.network.NetworkService;
import bisq.network.identity.NetworkId;
import bisq.offer.Direction;
import bisq.offer.amount.spec.QuoteSideFixedAmountSpec;
import bisq.offer.options.AccountOption;
import bisq.offer.options.CollateralOption;
import bisq.offer.options.OfferOptionUtil;
import bisq.offer.price.spec.FloatPriceSpec;
import bisq.persistence.PersistenceService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class MuSigOfferServiceTest {
    private final FiatPaymentMethod paymentMethod = FiatPaymentMethod.fromPaymentRail(FiatPaymentRail.ACH_TRANSFER);
    // The persistence client of the service reads its persistence in a shutdown hook.
    private final MuSigOfferService muSigOfferService = new MuSigOfferService(mock(PersistenceService.class, RETURNS_DEEP_STUBS),
            mock(NetworkService.class),
            mock(IdentityService.class));

    // The maker looks up the account of a taken offer with the salted account ID of the offer and the offer ID.
    @Test
    void accountOfAClonedOfferIsFoundWithTheIdOfTheClonedOffer() {
        Account<? extends PaymentMethod<?>, ?> account = account("account-id");
        Set<Account<? extends PaymentMethod<?>, ?>> accounts = Set.of(account);
        MuSigOffer offer = createOffer(account);

        NetworkId makerNetworkId = mock(NetworkId.class);

        MuSigOffer clonedOffer = muSigOfferService.cloneOffer(offer, makerNetworkId, accounts).orElseThrow();

        assertNotEquals(offer.getId(), clonedOffer.getId());
        assertSame(makerNetworkId, clonedOffer.getMakerNetworkId());
        Set<AccountOption> accountOptions = OfferOptionUtil.findAccountOptions(clonedOffer.getOfferOptions());
        assertEquals(1, accountOptions.size());
        AccountOption accountOption = accountOptions.iterator().next();
        assertEquals(Optional.of(account), OfferOptionUtil.findAccountFromSaltedAccountId(
                accounts, accountOption.getSaltedAccountId(), clonedOffer.getId()));
        assertEquals(OfferOptionUtil.findSymmetricSecurityDepositPercent(offer.getOfferOptions()),
                OfferOptionUtil.findSymmetricSecurityDepositPercent(clonedOffer.getOfferOptions()));
    }

    @Test
    void offerIsNotClonedWhenItsAccountDoesNotExistAnymore() {
        MuSigOffer offer = createOffer(account("removed-account-id"));

        assertTrue(muSigOfferService.cloneOffer(offer, mock(NetworkId.class), Set.of(account("other-account-id"))).isEmpty());
    }

    private MuSigOffer createOffer(Account<? extends PaymentMethod<?>, ?> account) {
        String offerId = "source-id";
        AccountOption accountOption = new AccountOption(paymentMethod,
                OfferOptionUtil.createdSaltedAccountId(account.getId(), offerId),
                Optional.empty(),
                List.of(),
                Optional.empty(),
                List.of(),
                OfferOptionUtil.createSaltedAccountPayloadHash(account.getAccountPayload(), offerId));
        return new MuSigOffer(offerId,
                mock(NetworkId.class),
                Direction.BUY,
                MarketRepository.getDefaultBtcFiatMarket(),
                new QuoteSideFixedAmountSpec(1_000_000),
                new FloatPriceSpec(0.02),
                List.of(paymentMethod),
                List.of(accountOption, new CollateralOption(0.25, 0.25)),
                "1.0.0");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Account<? extends PaymentMethod<?>, ?> account(String id) {
        AccountPayload accountPayload = mock(AccountPayload.class);
        when(accountPayload.serializeForHash()).thenReturn(id.getBytes());
        Account account = mock(Account.class);
        when(account.getId()).thenReturn(id);
        when(account.getPaymentMethod()).thenReturn(paymentMethod);
        when(account.getAccountPayload()).thenReturn(accountPayload);
        return account;
    }
}
