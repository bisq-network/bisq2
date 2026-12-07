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

package bisq.account.accounts.fiat;

import bisq.account.payment_method.fiat.FiatPaymentRail;
import bisq.common.proto.UnresolvableProtobufException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MbWayAccountPayloadTest {
    private static final byte[] SALT = new byte[32];
    private static final String PORTUGUESE_MOBILE_NR = "+351912345678";

    @Test
    void payloadSurvivesProtoRoundTrip() throws UnresolvableProtobufException {
        MbWayAccountPayload payload = new MbWayAccountPayload("id", SALT, PORTUGUESE_MOBILE_NR);

        MbWayAccountPayload parsed = MbWayAccountPayload.fromProto(payload.toProto(false));

        assertEquals(payload, parsed);
        assertEquals("PT", parsed.getCountryCode());
        assertEquals(FiatPaymentRail.MB_WAY, parsed.getPaymentMethod().getPaymentRail());
    }

    @Test
    void invalidMobileNrIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new MbWayAccountPayload("id", SALT, "12345"));
    }

    @Test
    void bisq1CompatibleFingerprintFallsBackToBisq2FingerprintAsMbWayIsNotInBisq1() {
        MbWayAccountPayload payload = new MbWayAccountPayload("id", SALT, PORTUGUESE_MOBILE_NR);

        assertArrayEquals(payload.getBisq2Fingerprint(), payload.getBisq1CompatibleFingerprint());
    }
}
