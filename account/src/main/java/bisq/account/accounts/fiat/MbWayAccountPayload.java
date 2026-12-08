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

import bisq.account.accounts.SingleCurrencyAccountPayload;
import bisq.account.accounts.util.AccountDataDisplayStringBuilder;
import bisq.account.accounts.util.AccountUtils;
import bisq.account.payment_method.fiat.FiatPaymentMethod;
import bisq.account.payment_method.fiat.FiatPaymentRail;
import bisq.common.proto.UnresolvableProtobufException;
import bisq.common.validation.PhoneNumberValidation;
import bisq.i18n.Res;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.extern.slf4j.Slf4j;

import java.nio.charset.StandardCharsets;

import static com.google.common.base.Preconditions.checkArgument;

@Getter
@Slf4j
@ToString
@EqualsAndHashCode(callSuper = true)
public final class MbWayAccountPayload extends CountryBasedAccountPayload implements SingleCurrencyAccountPayload {

    private final String mobileNr;

    public MbWayAccountPayload(String id, String mobileNr) {
        this(id, AccountUtils.generateSalt(), mobileNr);
    }

    public MbWayAccountPayload(String id, byte[] salt, String mobileNr) {
        super(id, salt, "PT");
        this.mobileNr = mobileNr;

        verify();
    }

    @Override
    public void verify() {
        super.verify();

        checkArgument(PhoneNumberValidation.isValid(mobileNr, "PT"));
    }

    @Override
    protected bisq.account.protobuf.CountryBasedAccountPayload.Builder getCountryBasedAccountPayloadBuilder(boolean serializeForHash) {
        return super.getCountryBasedAccountPayloadBuilder(serializeForHash).setMbWayAccountPayload(
                toMbWayAccountPayloadProto(serializeForHash));
    }

    private bisq.account.protobuf.MbWayAccountPayload toMbWayAccountPayloadProto(boolean serializeForHash) {
        return resolveBuilder(getMbWayAccountPayloadBuilder(serializeForHash), serializeForHash).build();
    }

    private bisq.account.protobuf.MbWayAccountPayload.Builder getMbWayAccountPayloadBuilder(boolean serializeForHash) {
        return bisq.account.protobuf.MbWayAccountPayload.newBuilder()
                .setMobileNr(mobileNr);
    }

    public static MbWayAccountPayload fromProto(bisq.account.protobuf.AccountPayload proto)
            throws UnresolvableProtobufException {
        try {
            bisq.account.protobuf.MbWayAccountPayload payload =
                    proto.getCountryBasedAccountPayload().getMbWayAccountPayload();
            return new MbWayAccountPayload(proto.getId(),
                    proto.getSalt().toByteArray(),
                    payload.getMobileNr()
            );
        } catch (RuntimeException e) {
            throw new UnresolvableProtobufException(e);
        }
    }

    @Override
    public FiatPaymentMethod getPaymentMethod() {
        return FiatPaymentMethod.fromPaymentRail(FiatPaymentRail.MB_WAY);
    }

    @Override
    public String getAccountDataDisplayString() {
        return new AccountDataDisplayStringBuilder(
                Res.get("paymentAccounts.mobileNr"), mobileNr
        ).toString();
    }

    @Override
    public byte[] getBisq1CompatibleFingerprint() {
        // Not used in Bisq 1
        return getBisq2Fingerprint();
    }

    @Override
    protected byte[] getBisq2Fingerprint() {
        byte[] data = mobileNr.getBytes(StandardCharsets.UTF_8);
        return super.getBisq2Fingerprint(data);
    }
}
