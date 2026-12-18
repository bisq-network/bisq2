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

package bisq.account.accounts.util;

import bisq.account.accounts.fiat.SameBankAccountPayload;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccountUtilsTest {
    @Test
    void sameBankAccountAcceptsItsBankIdWhereTheCountryHasOne() {
        SameBankAccountPayload payload = sameBankAccountPayload("AT", Optional.of("Raiffeisen"), Optional.of("32000"));

        assertEquals(Optional.of("32000"), AccountUtils.findBankIdentifier(payload));
        assertEquals(List.of("32000"), AccountUtils.getAcceptedBanks(payload));
    }

    // The account form has no bank ID for Brazil.
    @Test
    void sameBankAccountAcceptsItsBankNameWhereTheCountryHasNoBankId() {
        SameBankAccountPayload payload = sameBankAccountPayload("BR", Optional.of("Banco do Brasil"), Optional.empty());

        assertEquals(Optional.of("Banco do Brasil"), AccountUtils.findBankIdentifier(payload));
        assertEquals(List.of("Banco do Brasil"), AccountUtils.getAcceptedBanks(payload));
    }

    @Test
    void bankIdIsNotTheIdentifierWhereTheCountryHasNoBankId() {
        SameBankAccountPayload payload = sameBankAccountPayload("BR", Optional.of("Banco do Brasil"), Optional.of("001"));

        assertEquals(Optional.of("Banco do Brasil"), AccountUtils.findBankIdentifier(payload));
        assertEquals(List.of("Banco do Brasil"), AccountUtils.getAcceptedBanks(payload));
        assertEquals(Optional.of("001"), AccountUtils.getBankId(payload));
    }

    @Test
    void bankNameIsNotTheIdentifierWhereTheCountryHasABankId() {
        SameBankAccountPayload payload = sameBankAccountPayload("AT", Optional.of("Raiffeisen"), Optional.empty());

        assertTrue(AccountUtils.findBankIdentifier(payload).isEmpty());
        assertTrue(AccountUtils.getAcceptedBanks(payload).isEmpty());
    }

    // Bisq 1 has no bank ID for the United Kingdom and compares bank names there. Bisq 2 has one.
    @Test
    void bankIdIsTheIdentifierInACountryWhereOnlyBisq1HasNoBankId() {
        SameBankAccountPayload payload = sameBankAccountPayload("GB", Optional.of("Barclays"), Optional.of("20-00-00"));

        assertEquals(Optional.of("20-00-00"), AccountUtils.findBankIdentifier(payload));
        assertEquals(List.of("20-00-00"), AccountUtils.getAcceptedBanks(payload));
    }

    // The account form has neither a bank ID nor a bank name for Sweden.
    @Test
    void sameBankAccountWithoutBankIdAndBankNameAcceptsNoBank() {
        SameBankAccountPayload payload = sameBankAccountPayload("SE", Optional.empty(), Optional.empty());

        assertTrue(AccountUtils.findBankIdentifier(payload).isEmpty());
        assertTrue(AccountUtils.getAcceptedBanks(payload).isEmpty());
    }

    private static SameBankAccountPayload sameBankAccountPayload(String countryCode,
                                                                 Optional<String> bankName,
                                                                 Optional<String> bankId) {
        return new SameBankAccountPayload("id",
                countryCode,
                "EUR",
                Optional.of("Holder"),
                Optional.empty(),
                bankName,
                bankId,
                Optional.empty(),
                "1234567",
                Optional.empty(),
                Optional.empty());
    }
}
