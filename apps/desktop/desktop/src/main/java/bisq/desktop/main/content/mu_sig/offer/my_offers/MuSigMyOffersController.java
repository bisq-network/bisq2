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

package bisq.desktop.main.content.mu_sig.offer.my_offers;

import bisq.account.AccountService;
import bisq.bonded_roles.market_price.MarketPriceService;
import bisq.common.market.Market;
import bisq.common.market.MarketRepository;
import bisq.common.observable.Pin;
import bisq.common.observable.collection.CollectionObserver;
import bisq.common.util.StringUtils;
import bisq.desktop.ServiceProvider;
import bisq.desktop.common.threading.UIThread;
import bisq.desktop.common.view.Controller;
import bisq.desktop.common.view.Navigation;
import bisq.desktop.components.overlay.Popup;
import bisq.desktop.main.content.mu_sig.offer.MuSigOfferListItem;
import bisq.desktop.main.content.mu_sig.offer.draft.create_offer.MuSigCreateOfferController;
import bisq.desktop.navigation.NavigationTarget;
import bisq.i18n.Res;
import bisq.identity.IdentityService;
import bisq.mu_sig.MuSigService;
import bisq.offer.mu_sig.MuSigOffer;
import bisq.settings.SettingsService;
import bisq.user.banned.RateLimitExceededException;
import bisq.user.banned.UserProfileBannedException;
import bisq.user.identity.UserIdentityService;
import bisq.user.profile.UserProfileService;
import bisq.user.reputation.ReputationService;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

import java.util.Optional;

@Slf4j
public class MuSigMyOffersController implements Controller {
    @Getter
    private final MuSigMyOffersView view;
    private final MuSigMyOffersModel model;
    private final MuSigService muSigService;
    private final UserIdentityService userIdentityService;
    private final MarketPriceService marketPriceService;
    private final UserProfileService userProfileService;
    private final IdentityService identityService;
    private final ReputationService reputationService;
    private final AccountService accountService;
    private final SettingsService settingsService;
    private Pin offersPin;

    public MuSigMyOffersController(ServiceProvider serviceProvider) {
        muSigService = serviceProvider.getMuSigService();
        userIdentityService = serviceProvider.getUserService().getUserIdentityService();
        marketPriceService = serviceProvider.getBondedRolesService().getMarketPriceService();
        userProfileService = serviceProvider.getUserService().getUserProfileService();
        identityService = serviceProvider.getIdentityService();
        reputationService = serviceProvider.getUserService().getReputationService();
        accountService = serviceProvider.getAccountService();
        settingsService = serviceProvider.getSettingsService();

        model = new MuSigMyOffersModel();
        view = new MuSigMyOffersView(model, this);
    }

    @Override
    public void onActivate() {
        model.setMyUserProfileIds(userIdentityService.getMyUserProfileIds());
        model.setShouldShowMyProfileColumn(model.getMyUserProfileIds().size() > 1);
        model.setMuSigMarket(settingsService.getSelectedMuSigMarket().get());

        offersPin = muSigService.getObservableOffers().addObserver(new CollectionObserver<>() {
            @Override
            public void onAdded(MuSigOffer muSigOffer) {
                UIThread.run(() -> {
                    boolean isMyOffer = model.getMyUserProfileIds().contains(muSigOffer.getMakersUserProfileId());
                    if (isMyOffer) {
                        String offerId = muSigOffer.getId();
                        if (!model.getMuSigMyOffersIds().contains(offerId)) {
                            model.getMuSigMyOffersListItems().add(new MuSigOfferListItem(muSigOffer,
                                    marketPriceService,
                                    userProfileService,
                                    identityService,
                                    reputationService,
                                    accountService));
                            model.getMuSigMyOffersIds().add(offerId);
                            updateFilteredMuSigMyOffersListItems();
                        }
                    }
                });
            }

            @Override
            public void onRemoved(Object element) {
                if (element instanceof MuSigOffer muSigOffer) {
                    UIThread.run(() -> {
                        boolean isMyOffer = model.getMyUserProfileIds().contains(muSigOffer.getMakersUserProfileId());
                        if (isMyOffer) {
                            String offerId = muSigOffer.getId();
                            Optional<MuSigOfferListItem> toRemove = model.getMuSigMyOffersListItems().stream()
                                    .filter(item -> item.getOffer().getId().equals(offerId))
                                    .findAny();
                            toRemove.ifPresent(offer -> {
                                offer.dispose();
                                model.getMuSigMyOffersListItems().remove(offer);
                                model.getMuSigMyOffersIds().remove(offerId);
                            });
                            updateFilteredMuSigMyOffersListItems();
                        }
                    });
                }
            }

            @Override
            public void onCleared() {
                UIThread.run(() -> {
                    model.getMuSigMyOffersListItems().forEach(MuSigOfferListItem::dispose);
                    model.getMuSigMyOffersListItems().clear();
                    model.getMuSigMyOffersIds().clear();
                    updateFilteredMuSigMyOffersListItems();
                });
            }
        });
    }

    @Override
    public void onDeactivate() {
        model.getMuSigMyOffersListItems().forEach(MuSigOfferListItem::dispose);
        model.getMuSigMyOffersListItems().clear();
        model.getMuSigMyOffersIds().clear();

        offersPin.unbind();
    }

    void onCreateOffer() {
        Market market = model.getMuSigMarket() != null
                ? model.getMuSigMarket()
                : MarketRepository.getDefaultBtcFiatMarket();
        Navigation.navigateTo(NavigationTarget.MU_SIG_CREATE_OFFER,
                new MuSigCreateOfferController.InitData(market));
    }

    void onRemoveOffer(MuSigOffer muSigOffer) {
        new Popup().warning(Res.get("muSig.offer.listing.removeOffer.confirmation"))
                .actionButtonText(Res.get("confirmation.yes"))
                .onAction(() -> doRemoveOffer(muSigOffer))
                .closeButtonText(Res.get("confirmation.no"))
                .show();
    }

    void onCopyOffer(MuSigOffer muSigOffer) {
        new Popup().information(Res.get("muSig.offer.listing.copyOffer.confirmation"))
                .actionButtonText(Res.get("confirmation.yes"))
                .onAction(() -> doCopyOffer(muSigOffer))
                .closeButtonText(Res.get("confirmation.no"))
                .show();
    }

    void onGoToOffer(MuSigOffer muSigOffer) {
        muSigService.getSelectedMuSigOffer().set(muSigOffer);
        Navigation.navigateTo(NavigationTarget.MU_SIG_OFFERBOOK);
    }

    void applySearchPredicate(String searchText) {
        String string = searchText == null ? "" : searchText.toLowerCase();
        model.setSearchStringPredicate(item ->
                StringUtils.isEmpty(string)
                        || item.getMarket().getMarketDisplayName().toLowerCase().contains(string)
                        || item.getMakerUserProfile().getUserName().toLowerCase().contains(string)
                        || item.getOfferId().toLowerCase().contains(string)
                        || item.getOfferDateString().toLowerCase().contains(string)
                        || item.getBaseAmountAsString().contains(string)
                        || item.getQuoteAmountAsString().contains(string)
                        || item.getPriceWithCodeString().contains(string)
                        || item.getPaymentMethodsAsString().toLowerCase().contains(string));
        applyPredicates();
    }

    private void applyPredicates() {
        model.getFilteredMuSigMyOffersListItems().setPredicate(null);
        model.getFilteredMuSigMyOffersListItems().setPredicate(model.getMuSigMyOffersListItemsPredicate());
    }

    private void doRemoveOffer(MuSigOffer muSigOffer) {
        try {
            muSigService.removeOffer(muSigOffer);
        } catch (UserProfileBannedException e) {
            UIThread.run(() -> {
                // We do not inform banned users about being banned
            });
        } catch (RateLimitExceededException e) {
            UIThread.run(() -> {
                new Popup().warning(Res.get("muSig.offer.listing.rateLimitsExceeded.removeOffer.warning")).show();
            });
        }
    }

    private void doCopyOffer(MuSigOffer muSigOffer) {
        try {
            Optional<MuSigOffer> clonedOffer = muSigService.cloneOffer(muSigOffer);
            if (clonedOffer.isEmpty()) {
                new Popup().warning(Res.get("muSig.offer.listing.copyOffer.notPossible.warning")).show();
                return;
            }
            muSigService.publishOffer(clonedOffer.get()).whenComplete((result, throwable) -> {
                if (throwable != null) {
                    log.error("Publishing the copied offer failed", throwable);
                }
            });
        } catch (UserProfileBannedException e) {
            UIThread.run(() -> {
                // We do not inform banned users about being banned
            });
        } catch (RateLimitExceededException e) {
            UIThread.run(() -> {
                new Popup().warning(Res.get("muSig.offer.create.rateLimitsExceeded.publish.warning")).show();
            });
        }
    }

    private void updateFilteredMuSigMyOffersListItems() {
        model.getFilteredMuSigMyOffersListItems().setPredicate(null);
        model.getFilteredMuSigMyOffersListItems().setPredicate(model.getMuSigMyOffersListItemsPredicate());
    }
}
