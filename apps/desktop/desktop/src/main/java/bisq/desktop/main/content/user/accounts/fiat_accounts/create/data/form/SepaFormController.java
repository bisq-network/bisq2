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

package bisq.desktop.main.content.user.accounts.fiat_accounts.create.data.form;

import bisq.account.accounts.fiat.SepaAccountPayload;
import bisq.account.payment_method.fiat.FiatPaymentRailUtil;
import bisq.common.locale.Country;
import bisq.common.locale.CountryRepository;
import bisq.common.util.StringUtils;
import bisq.desktop.ServiceProvider;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

public class SepaFormController extends AbstractSepaFormController<SepaFormView, SepaFormModel, SepaAccountPayload> {
    public SepaFormController(ServiceProvider serviceProvider) {
        super(serviceProvider);
    }

    @Override
    protected SepaFormView createView() {
        return new SepaFormView(model, this);
    }

    @Override
    protected SepaFormModel createModel() {
        List<Country> allSepaCountries = FiatPaymentRailUtil.getAllSepaCountryCodes().stream()
                .map(CountryRepository::getCountry)
                .sorted(Comparator.comparing(Country::getName))
                .collect(Collectors.toList());
        List<Country> allEuroCountries = FiatPaymentRailUtil.getSepaEuroCountries().stream()
                .map(CountryRepository::getCountry)
                .sorted(Comparator.comparing(Country::getName))
                .collect(Collectors.toList());
        List<Country> allNonEuroCountries = FiatPaymentRailUtil.getSepaNonEuroCountries().stream()
                .map(CountryRepository::getCountry)
                .sorted(Comparator.comparing(Country::getName))
                .collect(Collectors.toList());
        return new SepaFormModel(StringUtils.createUid(),
                allSepaCountries,
                allEuroCountries,
                allNonEuroCountries);
    }

    @Override
    public SepaAccountPayload createAccountPayload() {
        List<String> acceptedCountryCodes = getAcceptedCountryCodes();
        return new SepaAccountPayload(model.getId(),
                model.getHolderName().get(),
                model.getIban().get(),
                model.getBic().get(),
                model.getSelectedCountryOfBank().get().getCode(),
                acceptedCountryCodes);
    }
}
