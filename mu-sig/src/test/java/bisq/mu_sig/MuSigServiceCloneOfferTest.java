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

package bisq.mu_sig;

import bisq.account.AccountService;
import bisq.account.accounts.Account;
import bisq.account.accounts.AccountPayload;
import bisq.account.payment_method.PaymentMethod;
import bisq.account.payment_method.fiat.FiatPaymentMethod;
import bisq.account.payment_method.fiat.FiatPaymentRail;
import bisq.bonded_roles.BondedRolesService;
import bisq.bonded_roles.market_price.MarketPrice;
import bisq.bonded_roles.market_price.MarketPriceService;
import bisq.chat.ChatService;
import bisq.common.market.Market;
import bisq.common.market.MarketRepository;
import bisq.common.monetary.PriceQuote;
import bisq.contract.ContractService;
import bisq.identity.Identity;
import bisq.identity.IdentityService;
import bisq.network.NetworkService;
import bisq.network.identity.NetworkId;
import bisq.notifications.NotificationService;
import bisq.offer.Direction;
import bisq.offer.OfferService;
import bisq.offer.amount.spec.BaseSideFixedAmountSpec;
import bisq.offer.amount.spec.QuoteSideFixedAmountSpec;
import bisq.offer.mu_sig.MuSigOffer;
import bisq.offer.mu_sig.MuSigOfferCopyException;
import bisq.offer.mu_sig.MuSigOfferService;
import bisq.offer.options.AccountOption;
import bisq.offer.options.CollateralOption;
import bisq.offer.options.OfferOptionUtil;
import bisq.offer.price.spec.FloatPriceSpec;
import bisq.persistence.PersistenceService;
import bisq.security.SecurityService;
import bisq.settings.SettingsService;
import bisq.support.SupportService;
import bisq.trade.TradeService;
import bisq.user.UserService;
import bisq.user.identity.UserIdentity;
import bisq.user.identity.UserIdentityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

class MuSigServiceCloneOfferTest {
    private static final String PROFILE_ID = "profile-id";
    private static final String OFFER_ID = "source-id";
    private static final Market USD_MARKET = MarketRepository.getUSDBitcoinMarket();

    private final FiatPaymentMethod paymentMethod = FiatPaymentMethod.fromPaymentRail(FiatPaymentRail.ACH_TRANSFER);
    private final List<Account<? extends PaymentMethod<?>, ?>> accounts = new ArrayList<>();
    private final Account<? extends PaymentMethod<?>, ?> account = account("account-id");
    private final NetworkId networkIdOfOffer = mock(NetworkId.class, RETURNS_DEEP_STUBS);
    private final NetworkId networkIdOfUserProfile = mock(NetworkId.class);
    private final MarketPriceService marketPriceService = mock(MarketPriceService.class);
    private UserIdentityService userIdentityService;
    private IdentityService identityService;
    private MuSigService muSigService;
    private MuSigOffer offer;

    @BeforeEach
    void setUp() {
        when(networkIdOfOffer.getPubKey().getId()).thenReturn(PROFILE_ID);
        accounts.add(account);
        AccountService accountService = mock(AccountService.class);
        when(accountService.getAccounts()).thenReturn(accounts);

        UserIdentity userIdentity = mock(UserIdentity.class, RETURNS_DEEP_STUBS);
        when(userIdentity.getUserProfile().getNetworkId()).thenReturn(networkIdOfUserProfile);
        userIdentityService = mock(UserIdentityService.class);
        when(userIdentityService.findUserIdentity(PROFILE_ID)).thenReturn(Optional.of(userIdentity));
        UserService userService = mock(UserService.class);
        when(userService.getUserIdentityService()).thenReturn(userIdentityService);

        identityService = mock(IdentityService.class);
        when(identityService.findActiveIdentity(networkIdOfUserProfile)).thenReturn(Optional.of(mock(Identity.class)));

        // The persistence client of the offer service reads its persistence in a shutdown hook.
        MuSigOfferService muSigOfferService = new MuSigOfferService(mock(PersistenceService.class, RETURNS_DEEP_STUBS),
                mock(NetworkService.class),
                mock(IdentityService.class));
        OfferService offerService = mock(OfferService.class);
        when(offerService.getMuSigOfferService()).thenReturn(muSigOfferService);

        // 100 USD at a market price of 100,000 USD are within every limit.
        applyMarketPrice(100_000);
        BondedRolesService bondedRolesService = mock(BondedRolesService.class);
        when(bondedRolesService.getMarketPriceService()).thenReturn(marketPriceService);

        muSigService = spy(new MuSigService(mock(PersistenceService.class),
                mock(SecurityService.class),
                mock(NetworkService.class),
                identityService,
                bondedRolesService,
                accountService,
                offerService,
                mock(ContractService.class),
                userService,
                mock(ChatService.class),
                mock(SettingsService.class),
                mock(SupportService.class),
                mock(NotificationService.class),
                mock(TradeService.class, RETURNS_DEEP_STUBS)));
        doReturn(true).when(muSigService).isActivated();

        AccountOption accountOption = new AccountOption(paymentMethod,
                OfferOptionUtil.createdSaltedAccountId(account.getId(), OFFER_ID),
                Optional.empty(),
                List.of(),
                Optional.empty(),
                List.of(),
                OfferOptionUtil.createSaltedAccountPayloadHash(account.getAccountPayload(), OFFER_ID));
        offer = new MuSigOffer(OFFER_ID,
                networkIdOfOffer,
                Direction.BUY,
                USD_MARKET,
                new QuoteSideFixedAmountSpec(1_000_000),
                new FloatPriceSpec(0.02),
                List.of(paymentMethod),
                List.of(accountOption, new CollateralOption(0.25, 0.25)),
                "1.0.0");
    }

    @Test
    void copyHasTheNetworkIdOfTheUserProfileAndAccountOptionsForItsOwnId() {
        MuSigOffer copy = muSigService.cloneOffer(offer);

        assertNotEquals(OFFER_ID, copy.getId());
        assertSame(networkIdOfUserProfile, copy.getMakerNetworkId());
        Set<AccountOption> accountOptions = OfferOptionUtil.findAccountOptions(copy.getOfferOptions());
        assertEquals(1, accountOptions.size());
        AccountOption accountOption = accountOptions.iterator().next();
        assertEquals(Optional.of(account), OfferOptionUtil.findAccountFromSaltedAccountId(
                Set.copyOf(accounts), accountOption.getSaltedAccountId(), copy.getId()));
        assertEquals(offer.getAmountSpec(), copy.getAmountSpec());
        assertEquals(offer.getPriceSpec(), copy.getPriceSpec());

        assertEquals(OFFER_ID, offer.getId());
        assertSame(networkIdOfOffer, offer.getMakerNetworkId());
    }

    @Test
    void noCopyWithoutAUserIdentityOfTheMaker() {
        when(userIdentityService.findUserIdentity(PROFILE_ID)).thenReturn(Optional.empty());

        assertCopyFails(MuSigOfferCopyException.Reason.NO_PUBLISHING_IDENTITY);
    }

    // After a transport was added, the network ID of the identity differs from the one of the user profile. The node
    // could store such a copy but not publish it.
    @Test
    void noCopyWhenNoActiveIdentityHasTheNetworkIdOfTheUserProfile() {
        when(identityService.findActiveIdentity(networkIdOfUserProfile)).thenReturn(Optional.empty());

        assertCopyFails(MuSigOfferCopyException.Reason.NO_PUBLISHING_IDENTITY);
    }

    @Test
    void noCopyWhenThePaymentAccountOfTheOfferIsGone() {
        accounts.clear();
        accounts.add(account("other-account-id"));

        assertCopyFails(MuSigOfferCopyException.Reason.ACCOUNT_NOT_USABLE);
    }

    // The user-specific limit of a buyer of Bitcoin is 4,000 USD. The offer is created at 100 USD.
    @Test
    void noCopyWhenTheAmountIsAboveTheCurrentLimitOfTheMaker() {
        offer = new MuSigOffer(OFFER_ID,
                networkIdOfOffer,
                Direction.BUY,
                USD_MARKET,
                new BaseSideFixedAmountSpec(4_200_000),
                new FloatPriceSpec(0.0),
                List.of(paymentMethod),
                offer.getOfferOptions(),
                "1.0.0");
        applyMarketPrice(95_000);
        assertNotEquals(OFFER_ID, muSigService.cloneOffer(offer).getId(), "0.042 BTC are worth 3,990 USD");

        applyMarketPrice(100_000);

        assertCopyFails(MuSigOfferCopyException.Reason.AMOUNT_OUTSIDE_LIMITS);
    }

    @Test
    void noCopyWithoutAMarketPrice() {
        when(marketPriceService.findMarketPriceQuote(USD_MARKET)).thenReturn(Optional.empty());
        when(marketPriceService.findMarketPrice(USD_MARKET)).thenReturn(Optional.empty());

        assertCopyFails(MuSigOfferCopyException.Reason.NO_MARKET_PRICE);
    }

    private void assertCopyFails(MuSigOfferCopyException.Reason reason) {
        MuSigOfferCopyException exception = assertThrows(MuSigOfferCopyException.class, () -> muSigService.cloneOffer(offer));
        assertEquals(reason, exception.getReason());
    }

    private void applyMarketPrice(long usdPerBitcoin) {
        PriceQuote priceQuote = PriceQuote.fromFiatPrice(usdPerBitcoin, "USD");
        MarketPrice marketPrice = mock(MarketPrice.class);
        when(marketPrice.getPriceQuote()).thenReturn(priceQuote);
        when(marketPrice.isValidDate()).thenReturn(true);
        when(marketPriceService.findMarketPriceQuote(USD_MARKET)).thenReturn(Optional.of(priceQuote));
        when(marketPriceService.findMarketPrice(USD_MARKET)).thenReturn(Optional.of(marketPrice));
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
