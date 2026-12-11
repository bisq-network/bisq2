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

import lombok.Getter;

/**
 * Thrown when an offer cannot be copied (docs/specifications/offer/mu-sig/copy-offer.md).
 */
@Getter
public class MuSigOfferCopyException extends RuntimeException {
    public enum Reason {
        NO_PUBLISHING_IDENTITY,
        ACCOUNT_NOT_USABLE,
        NO_MARKET_PRICE,
        AMOUNT_OUTSIDE_LIMITS
    }

    private final Reason reason;

    public MuSigOfferCopyException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }
}
