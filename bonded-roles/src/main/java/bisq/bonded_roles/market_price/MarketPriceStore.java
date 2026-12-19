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

import bisq.common.market.Market;
import bisq.common.market.MarketRepository;
import bisq.common.observable.Observable;
import bisq.common.observable.map.ObservableHashMap;
import bisq.common.observable.map.ReadOnlyObservableMap;
import bisq.common.proto.ProtoResolver;
import bisq.common.proto.ProtobufUtils;
import bisq.common.proto.UnresolvableProtobufException;
import bisq.common.proto.UnresolvableProtobufMessageException;
import bisq.persistence.PersistableStore;
import bisq.persistence.UnreadableStoreFilePolicy;
import com.google.protobuf.InvalidProtocolBufferException;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

@Getter(AccessLevel.PACKAGE)
@NoArgsConstructor(access = AccessLevel.PACKAGE)
@Slf4j
final class MarketPriceStore implements PersistableStore<MarketPriceStore> {
    @Getter(AccessLevel.NONE)
    private final ObservableHashMap<Market, MarketPrice> marketPriceByCurrencyMap = new ObservableHashMap<>();
    // Only the store changes the prices, so that the snapshot and the observable map always hold the same prices.
    private final ReadOnlyObservableMap<Market, MarketPrice> readOnlyMarketPriceByCurrencyMap =
            marketPriceByCurrencyMap.asReadOnly();
    private final Observable<Market> selectedMarket = new Observable<>(MarketRepository.getDefaultBtcFiatMarket());
    // All market prices as one unmodifiable map. It is replaced in one step before the observable map changes, so a
    // reader of the snapshot never sees a part of an update.
    private volatile Map<Market, MarketPrice> marketPriceSnapshot = Map.of();

    private MarketPriceStore(Map<Market, MarketPrice> marketPriceByCurrencyMap, Market selectedMarket) {
        putAllMarketPrices(marketPriceByCurrencyMap);
        this.selectedMarket.set(selectedMarket);
    }

    @Override
    public bisq.bonded_roles.protobuf.MarketPriceStore.Builder getBuilder(boolean serializeForHash) {
        return bisq.bonded_roles.protobuf.MarketPriceStore.newBuilder()
                .putAllMarketPriceByCurrencyMap(marketPriceByCurrencyMap.entrySet().stream()
                        .collect(Collectors.toMap(e -> e.getKey().getMarketCodes(),
                                e -> e.getValue().toProto(serializeForHash))))
                .setSelectedMarket(selectedMarket.get().toProto(serializeForHash));
    }

    @Override
    public bisq.bonded_roles.protobuf.MarketPriceStore toProto(boolean serializeForHash) {
        return unsafeToProto(serializeForHash);
    }

    public static MarketPriceStore fromProto(bisq.bonded_roles.protobuf.MarketPriceStore proto)
            throws UnresolvableProtobufException {
        try {
            Map<String, bisq.bonded_roles.protobuf.MarketPrice> protosOfKnownMarkets =
                    proto.getMarketPriceByCurrencyMapMap().entrySet().stream()
                            .filter(e -> MarketRepository.findAnyMarketByMarketCodes(e.getKey()).isPresent())
                            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
            Map<Market, MarketPrice> map = ProtobufUtils.fromProtoEntryStreamSkippingInvalid(protosOfKnownMarkets,
                            MarketPrice::fromProto)
                    // An earlier version could persist a price which is not positive. We skip only that price.
                    .filter(e -> {
                        boolean hasPositivePrice = e.getValue().hasPositivePrice();
                        if (!hasPositivePrice) {
                            log.warn("We skip a persisted market price which is not positive. market={}", e.getKey());
                        }
                        return hasPositivePrice;
                    })
                    .collect(Collectors.toMap(
                            e -> MarketRepository.findAnyMarketByMarketCodes(e.getKey()).orElseThrow(),
                            Map.Entry::getValue));
            return new MarketPriceStore(map, Market.fromProto(proto.getSelectedMarket()));
        } catch (RuntimeException e) {
            throw new UnresolvableProtobufException(e);
        }
    }

    @Override
    public ProtoResolver<PersistableStore<?>> getResolver() {
        return any -> {
            try {
                return fromProto(any.unpack(bisq.bonded_roles.protobuf.MarketPriceStore.class));
            } catch (InvalidProtocolBufferException e) {
                throw new UnresolvableProtobufMessageException(e);
            }
        };
    }

    /**
     * The market prices come from the network, so no copy is kept when the file cannot be read completely.
     */
    @Override
    public UnreadableStoreFilePolicy getUnreadableStoreFilePolicy() {
        return UnreadableStoreFilePolicy.NO_ARCHIVE;
    }

    @Override
    public MarketPriceStore getClone() {
        return new MarketPriceStore(marketPriceSnapshot, selectedMarket.get());
    }

    @Override
    public void applyPersisted(MarketPriceStore persisted) {
        Map<Market, MarketPrice> map = persisted.getReadOnlyMarketPriceByCurrencyMap().entrySet().stream()
                .peek(e -> e.getValue().setSource(MarketPrice.Source.PERSISTED))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        marketPriceSnapshot = Map.copyOf(map);
        marketPriceByCurrencyMap.clear();
        marketPriceByCurrencyMap.putAll(map);
        selectedMarket.set(persisted.getSelectedMarket().get());
    }

    // Not thread safe on its own: two concurrent calls could lose an update of the snapshot. The service calls it only
    // under its lock for applying prices. The constructor calls it on a new store, and applyPersisted runs at startup
    // before the service applies any price.
    void putAllMarketPrices(Map<Market, MarketPrice> marketPrices) {
        Map<Market, MarketPrice> updatedSnapshot = new HashMap<>(marketPriceSnapshot);
        updatedSnapshot.putAll(marketPrices);
        marketPriceSnapshot = Map.copyOf(updatedSnapshot);
        marketPriceByCurrencyMap.putAll(marketPrices);
    }
}