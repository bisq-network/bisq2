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

package bisq.bonded_roles.market_price;

import bisq.bonded_roles.BondedRoleType;
import bisq.bonded_roles.bonded_role.AuthorizedBondedRole;
import bisq.bonded_roles.bonded_role.AuthorizedBondedRolesService;
import bisq.bonded_roles.bonded_role.BondedRole;
import bisq.common.application.DevMode;
import bisq.common.application.Service;
import bisq.common.encoding.Hex;
import bisq.common.market.Market;
import bisq.common.market.MarketRepository;
import bisq.common.monetary.PriceQuote;
import bisq.common.observable.Pin;
import bisq.common.observable.ReadOnlyObservable;
import bisq.common.observable.map.ReadOnlyObservableMap;
import bisq.network.NetworkService;
import bisq.network.p2p.services.data.storage.auth.authorized.AuthorizedData;
import bisq.persistence.DbSubDirectory;
import bisq.persistence.Persistence;
import bisq.persistence.PersistenceService;
import bisq.persistence.RateLimitedPersistenceClient;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

/**
 * Getting the market price data from either the marketPriceRequestService or as AuthorizedMarketPriceData
 * from the P2P network. We update the map in the store with the entries which have a more recent timestamp.
 * We persist the price data so after the first start they are available initially.
 * Client code need to ensure that the price data are not too old to be considered reliable.
 */

@Slf4j
public class DefaultMarketPriceService extends RateLimitedPersistenceClient<MarketPriceStore>
        implements Service, AuthorizedBondedRolesService.Listener, MarketPriceService {
    @Getter
    private final MarketPriceStore persistableStore = new MarketPriceStore();
    @Getter
    private final Persistence<MarketPriceStore> persistence;
    private final AuthorizedBondedRolesService authorizedBondedRolesService;
    @Getter
    private final Optional<MarketPriceRequestService> marketPriceRequestService;
    // Applies one update of the prices at a time, so the snapshot and the observable map get the updates in the same
    // order. The observers of the market prices run while the lock is held, and some of them take locks of their own.
    // So code which applies prices must not hold a lock which an observer may take. Readers of the snapshot never take
    // this lock.
    private final Object applyNewMapLock = new Object();
    private Pin marketPriceByCurrencyMapPin;
    @Getter
    private Optional<AuthorizedBondedRole> marketPriceProvidingOracle = Optional.empty();

    public DefaultMarketPriceService(com.typesafe.config.Config marketPrice,
                                     PersistenceService persistenceService,
                                     NetworkService networkService,
                                     AuthorizedBondedRolesService authorizedBondedRolesService) {
        boolean enabled = marketPrice.getBoolean("enabled");
        this.authorizedBondedRolesService = authorizedBondedRolesService;
        marketPriceRequestService = enabled
                ? Optional.of(new MarketPriceRequestService(MarketPriceRequestService.Config.from(marketPrice), networkService))
                : Optional.empty();
        persistence = persistenceService.getOrCreatePersistence(this, DbSubDirectory.SETTINGS, persistableStore);
    }


    /* --------------------------------------------------------------------- */
    // Service
    /* --------------------------------------------------------------------- */

    public CompletableFuture<Boolean> initialize() {
        log.info("initialize");

        authorizedBondedRolesService.addListener(this);
        setSelectedMarket(MarketRepository.getDefaultBtcFiatMarket());

        return marketPriceRequestService
                .map(service -> {
                    marketPriceByCurrencyMapPin = service.getMarketPriceByCurrencyMap()
                            .addObserver(() -> applyNewMap(service.getMarketPriceByCurrencyMap()));

                    // Ensure we have at least some outdated price data in case the clearnet provider is offline and
                    // no persisted data are present
                    if (DevMode.isDevMode() && getMarketPriceByCurrencyMap().isEmpty()) {
                        applyNewMap(service.loadStaticDevMarketPrice());
                    }
                    return service.initialize();
                })
                .orElseGet(() -> CompletableFuture.completedFuture(true));
    }


    public CompletableFuture<Boolean> shutdown() {
        if (marketPriceByCurrencyMapPin != null) {
            marketPriceByCurrencyMapPin.unbind();
        }
        authorizedBondedRolesService.removeListener(this);

        return marketPriceRequestService
                .map(MarketPriceRequestService::shutdown)
                .orElseGet(() -> CompletableFuture.completedFuture(true));
    }



    /* --------------------------------------------------------------------- */
    // AuthorizedBondedRolesService.Listener
    /* --------------------------------------------------------------------- */

    @Override
    public void onAuthorizedDataAdded(AuthorizedData authorizedData) {
        if (authorizedData.getAuthorizedDistributedData() instanceof AuthorizedMarketPriceData) {
            if (isAuthorized(authorizedData)) {
                AuthorizedMarketPriceData authorizedMarketPriceData = (AuthorizedMarketPriceData) authorizedData.getAuthorizedDistributedData();
                String authorizedDataPubKey = Hex.encode(authorizedData.getAuthorizedPublicKeyBytes());
                marketPriceProvidingOracle = authorizedBondedRolesService.getBondedRoles().stream()
                        .map(BondedRole::getAuthorizedBondedRole)
                        .filter(authorizedBondedRole -> authorizedBondedRole.getAuthorizedPublicKey().equals(authorizedDataPubKey))
                        .findAny();
                // The oracle data keeps the prices of markets which this node does not know, as its signature covers
                // all entries. The node uses only the prices of the markets which it knows.
                Map<Market, MarketPrice> map = authorizedMarketPriceData.getMarketPriceByCurrencyMap().entrySet().stream()
                        .filter(e -> MarketRepository.findAnyMarketByMarketCodes(e.getKey().getMarketCodes()).isPresent())
                        .peek(e -> e.getValue().setSource(MarketPrice.Source.PROPAGATED_IN_NETWORK))
                        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
                applyNewMap(map);
            }
        }
    }


    /* --------------------------------------------------------------------- */
    // API
    /* --------------------------------------------------------------------- */

    @Override
    public void setSelectedMarket(Market market) {
        if (persistableStore.getSelectedMarket().set(market)) {
            persist();
        }
    }

    @Override
    public ReadOnlyObservable<Market> getSelectedMarket() {
        return persistableStore.getSelectedMarket();
    }

    @Override
    public Optional<MarketPrice> findMarketPrice(Market market) {
        return Optional.ofNullable(getMarketPriceSnapshot().get(market));
    }

    @Override
    public Optional<PriceQuote> findMarketPriceQuote(Market market) {
        return findMarketPrice(market).map(MarketPrice::getPriceQuote);
    }

    @Override
    public PriceQuote getMarketPriceQuoteOrThrow(Market market) {
        return findMarketPriceQuote(market)
                .orElseThrow(() -> new NoSuchElementException("No market price found for market: " + market));
    }

    @Override
    public ReadOnlyObservableMap<Market, MarketPrice> getMarketPriceByCurrencyMap() {
        return persistableStore.getReadOnlyMarketPriceByCurrencyMap();
    }

    @Override
    public Map<Market, MarketPrice> getMarketPriceSnapshot() {
        return persistableStore.getMarketPriceSnapshot();
    }

    @Override
    public boolean hasMarketPrice(Market market) {
        return getMarketPriceSnapshot().containsKey(market);
    }


    /* --------------------------------------------------------------------- */
    // Private
    /* --------------------------------------------------------------------- */

    private boolean isAuthorized(AuthorizedData authorizedData) {
        // The oracle node runs the MarketPricePropagationService. The BondedRoleType.MARKET_PRICE_NODE runs
        // the market price node which is used for requests from user apps or the MarketPricePropagationService.
        // AuthorizedMarketPriceData provide better resilience for market price data, specially at startup in case the
        // request to the market price node fails.
        return authorizedBondedRolesService.hasAuthorizedPubKey(authorizedData, BondedRoleType.ORACLE_NODE);
    }

    // All market prices of the price node and of the oracle data enter the market prices of this node here
    private void applyNewMap(Map<Market, MarketPrice> newMap) {
        if (newMap.isEmpty()) {
            return;
        }

        synchronized (applyNewMapLock) {
            Map<Market, MarketPrice> mapOfNewEntries = getMapOfNewEntries(withPositivePrices(newMap));
            if (mapOfNewEntries.isEmpty()) {
                return;
            }
            persistableStore.putAllMarketPrices(mapOfNewEntries);
            persist();
        }
    }

    // The oracle data can contain a price which is not positive, for example from an oracle node of an earlier version.
    // We skip only that price and use the other prices. The oracle data itself stays unchanged: its signature covers
    // all entries.
    private static Map<Market, MarketPrice> withPositivePrices(Map<Market, MarketPrice> map) {
        return map.entrySet().stream()
                .filter(e -> {
                    boolean hasPositivePrice = e.getValue().hasPositivePrice();
                    if (!hasPositivePrice) {
                        log.warn("We ignore a market price which is not positive. market={}", e.getKey());
                    }
                    return hasPositivePrice;
                })
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    // Filters the new map for new entries or entries with a newer timestamp as the existing one.
    private Map<Market, MarketPrice> getMapOfNewEntries(Map<Market, MarketPrice> newMap) {
        Map<Market, MarketPrice> marketPriceSnapshot = getMarketPriceSnapshot();
        return newMap.entrySet().stream()
                .filter(e -> {
                    MarketPrice marketPrice = marketPriceSnapshot.get(e.getKey());
                    if (marketPrice == null) {
                        return true;
                    }
                    return e.getValue().getTimestamp() > marketPrice.getTimestamp();
                })
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }
}
