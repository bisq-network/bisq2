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

import bisq.account.accounts.AccountPayload;
import bisq.common.locale.Country;
import bisq.common.locale.CountryRepository;
import bisq.common.util.StringUtils;
import bisq.desktop.ServiceProvider;
import org.fxmisc.easybind.EasyBind;
import org.fxmisc.easybind.Subscription;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

abstract class AbstractSepaFormController<V extends FormView<M, ?>,
        M extends AbstractSepaFormModel, P extends AccountPayload<?>> extends FormController<V, M, P> {
    private Subscription ibanPin;

    protected AbstractSepaFormController(ServiceProvider serviceProvider) {
        super(serviceProvider);
    }

    @Override
    public void onActivate() {
        super.onActivate();
        model.getRunValidation().set(false);
        model.getCountryErrorVisible().set(false);
        model.getAcceptedCountriesErrorVisible().set(false);

        Country defaultCountry = CountryRepository.getDefaultCountry();
        if (model.getSelectedCountryOfBank().get() == null &&
                model.getAllSepaCountries().contains(defaultCountry)) {
            model.getSelectedCountryOfBank().set(defaultCountry);
            model.getSepaIbanValidator().setRestrictedToCountryCode(defaultCountry.getCode());
        }

        ibanPin = EasyBind.subscribe(model.getIban(), iban -> {
            if (StringUtils.isNotEmpty(iban) && iban.length() >= 2 && model.getSelectedCountryOfBank().get() == null) {
                String ibanCountryCode = iban.substring(0, 2).toUpperCase();
                Country country = CountryRepository.getCountry(ibanCountryCode);
                if (model.getAllSepaCountries().contains(country)) {
                    setSelectedCountry(country);
                }
            }
        });
    }

    @Override
    public void onDeactivate() {
        super.onDeactivate();
        ibanPin.unsubscribe();
    }

    protected List<String> getAcceptedCountryCodes() {
        return getAcceptedCountries().stream()
                .map(Country::getCode)
                .collect(Collectors.toList());
    }

    @Override
    public boolean validate() {
        boolean isCountrySet = model.getSelectedCountryOfBank().get() != null;
        model.getCountryErrorVisible().set(!isCountrySet);

        boolean acceptedCountriesValid = !getAcceptedCountries().isEmpty();
        model.getAcceptedCountriesErrorVisible().set(!acceptedCountriesValid);

        boolean holderNameValid = model.getHolderNameValidator().validateAndGet();
        boolean ibanValid = model.getSepaIbanValidator().validateAndGet();
        boolean bicValid = model.getSepaBicValidator().validateAndGet();

        boolean isValid = isCountrySet &&
                acceptedCountriesValid &&
                holderNameValid &&
                ibanValid &&
                bicValid;
        model.getRunValidation().set(true);
        return isValid;
    }

    void onValidationDone() {
        model.getRunValidation().set(false);
    }

    void onCountryOfBankSelected(Country selectedCountry) {
        setSelectedCountry(selectedCountry);
    }

    void onSelectAcceptedCountry(Country country, boolean selected, boolean isEuroCountry) {
        if (isEuroCountry) {
            if (selected) {
                model.getAcceptedEuroCountries().add(country);
            } else {
                model.getAcceptedEuroCountries().remove(country);
            }
        } else {
            if (selected) {
                model.getAcceptedNonEuroCountries().add(country);
            } else {
                model.getAcceptedNonEuroCountries().remove(country);
            }
        }
        model.getAcceptedCountriesErrorVisible().set(getAcceptedCountries().isEmpty());
    }

    private void setSelectedCountry(Country selectedCountry) {
        model.getSelectedCountryOfBank().set(selectedCountry);
        model.getCountryErrorVisible().set(false);
        model.getSepaIbanValidator().setRestrictedToCountryCode(selectedCountry.getCode());
    }

    private ArrayList<Country> getAcceptedCountries() {
        ArrayList<Country> acceptedCountries = new ArrayList<>(model.getAcceptedEuroCountries());
        acceptedCountries.addAll(model.getAcceptedNonEuroCountries());
        return acceptedCountries;
    }
}
