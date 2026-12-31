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

package bisq.desktop.main.content.mu_sig.offer;

import bisq.desktop.common.threading.UIThread;
import bisq.desktop.components.overlay.Popup;
import bisq.i18n.Res;
import bisq.mu_sig.MuSigService;
import bisq.offer.mu_sig.MuSigOffer;
import bisq.offer.mu_sig.MuSigOfferCopyException;
import bisq.user.banned.RateLimitExceededException;
import bisq.user.banned.UserProfileBannedException;
import lombok.extern.slf4j.Slf4j;

import java.util.function.Consumer;

/**
 * The copy offer action of the MuSig offer lists: asks the user, creates the copy and publishes it
 * (docs/specifications/offer/mu-sig/copy-offer.md).
 */
@Slf4j
public class MuSigOfferCopyFlow {
    private final MuSigService muSigService;

    public MuSigOfferCopyFlow(MuSigService muSigService) {
        this.muSigService = muSigService;
    }

    // The publishedHandler is called on the JavaFX thread when the copy was published.
    public void confirmAndCopy(MuSigOffer muSigOffer, Consumer<MuSigOffer> publishedHandler) {
        new Popup().information(Res.get("muSig.offer.listing.copyOffer.confirmation"))
                .actionButtonText(Res.get("confirmation.yes"))
                .onAction(() -> copy(muSigOffer, publishedHandler))
                .closeButtonText(Res.get("confirmation.no"))
                .show();
    }

    private void copy(MuSigOffer muSigOffer, Consumer<MuSigOffer> publishedHandler) {
        try {
            MuSigOffer copy = muSigService.cloneOffer(muSigOffer);
            muSigService.publishOffer(copy).whenComplete((result, throwable) -> UIThread.run(() -> {
                // The copy is stored before it is published. If the data store rejects it, the result has no
                // broadcasts. The stored copy is published again later.
                if (throwable == null && !result.isEmpty()) {
                    publishedHandler.accept(copy);
                } else {
                    if (throwable != null) {
                        log.error("Publishing the copied offer failed", throwable);
                    }
                    new Popup().warning(Res.get("muSig.offer.listing.copyOffer.notPublished.warning")).show();
                }
            }));
        } catch (MuSigOfferCopyException e) {
            new Popup().warning(Res.get(getWarningKey(e.getReason()))).show();
        } catch (UserProfileBannedException e) {
            // We do not inform banned users about being banned
        } catch (RateLimitExceededException e) {
            new Popup().warning(Res.get("muSig.offer.create.rateLimitsExceeded.publish.warning")).show();
        }
    }

    private static String getWarningKey(MuSigOfferCopyException.Reason reason) {
        return switch (reason) {
            case NO_PUBLISHING_IDENTITY -> "muSig.offer.listing.copyOffer.noPublishingIdentity.warning";
            case ACCOUNT_NOT_USABLE -> "muSig.offer.listing.copyOffer.accountNotUsable.warning";
            case NO_MARKET_PRICE -> "muSig.offer.listing.copyOffer.noMarketPrice.warning";
            case AMOUNT_OUTSIDE_LIMITS -> "muSig.offer.listing.copyOffer.amountOutsideLimits.warning";
        };
    }
}
