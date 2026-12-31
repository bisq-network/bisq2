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

package bisq.api.rest_api.endpoints.trades;

import bisq.account.payment_method.BitcoinPaymentMethod;
import bisq.account.payment_method.BitcoinPaymentMethodSpec;
import bisq.account.payment_method.BitcoinPaymentRail;
import bisq.api.dto.DtoMappings;
import bisq.api.web_socket.domain.ClosedTradeItemsService;
import bisq.bisq_easy.BisqEasyService;
import bisq.bonded_roles.market_price.MarketPrice;
import bisq.bonded_roles.market_price.MarketPriceService;
import bisq.chat.ChatChannelDomain;
import bisq.chat.ChatChannelSelectionService;
import bisq.chat.ChatService;
import bisq.chat.bisq_easy.offerbook.BisqEasyOfferbookChannel;
import bisq.chat.bisq_easy.offerbook.BisqEasyOfferbookChannelService;
import bisq.chat.bisq_easy.offerbook.BisqEasyOfferbookMessage;
import bisq.chat.bisq_easy.open_trades.BisqEasyOpenTradeChannel;
import bisq.chat.bisq_easy.open_trades.BisqEasyOpenTradeChannelService;
import bisq.chat.priv.LeavePrivateChatManager;
import bisq.common.market.MarketRepository;
import bisq.common.observable.collection.ObservableSet;
import bisq.contract.bisq_easy.BisqEasyContract;
import bisq.i18n.Res;
import bisq.offer.bisq_easy.BisqEasyOffer;
import bisq.support.SupportService;
import bisq.support.mediation.bisq_easy.BisqEasyMediationRequestService;
import bisq.trade.TradeRestrictedException;
import bisq.trade.TradeService;
import bisq.trade.bisq_easy.BisqEasyTrade;
import bisq.trade.bisq_easy.BisqEasyTradeService;
import bisq.trade.bisq_easy.validation.MarketPriceNotCurrentException;
import bisq.trade.exceptions.TradeProtocolException;
import bisq.trade.exceptions.TradeProtocolFailure;
import bisq.user.UserService;
import bisq.user.banned.BannedUserService;
import bisq.user.identity.UserIdentity;
import bisq.user.identity.UserIdentityService;
import jakarta.ws.rs.container.AsyncResponse;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TradeRestApiTest {
    private static final String TRADE_ID = "trade-1";
    private static final String ACCOUNT_DATA = "Peter Tosh, 123456789";
    private static final String USER_NAME = "alice";
    private static final String PAYMENT_PROOF_LOG_KEY = "bisqEasy.tradeState.info.seller.phase3a.tradeLogMessage";

    private final ChatService chatService = mock(ChatService.class, RETURNS_DEEP_STUBS);
    private final BisqEasyTradeService bisqEasyTradeService = mock(BisqEasyTradeService.class);
    private final BisqEasyService bisqEasyService = mock(BisqEasyService.class);
    private final BisqEasyOpenTradeChannel channel = mock(BisqEasyOpenTradeChannel.class, RETURNS_DEEP_STUBS);
    private final BisqEasyTrade openTrade = mock(BisqEasyTrade.class, RETURNS_DEEP_STUBS);

    @Test
    void accountDataBannedReturnsTrueWhenTheSellersAccountDataIsBanned() {
        givenTrade(ACCOUNT_DATA);
        when(bisqEasyService.isAccountDataBanned(ACCOUNT_DATA)).thenReturn(true);

        Response response = restApi().isAccountDataBanned(TRADE_ID);

        assertThat(response.getStatus()).isEqualTo(Response.Status.OK.getStatusCode());
        assertThat(response.getEntity()).isEqualTo(new AccountDataBannedResponse(true));
        verify(bisqEasyTradeService, never()).cancelTrade(any());
    }

    @Test
    void accountDataBannedReturnsFalseWhenTheSellersAccountDataIsNotBanned() {
        givenTrade(ACCOUNT_DATA);
        when(bisqEasyService.isAccountDataBanned(ACCOUNT_DATA)).thenReturn(false);

        Response response = restApi().isAccountDataBanned(TRADE_ID);

        assertThat(response.getStatus()).isEqualTo(Response.Status.OK.getStatusCode());
        assertThat(response.getEntity()).isEqualTo(new AccountDataBannedResponse(false));
        verify(bisqEasyService).isAccountDataBanned(ACCOUNT_DATA);
    }

    @Test
    void accountDataBannedReturnsFalseWithoutCheckingWhenTheTradeHasNoAccountDataYet() {
        givenTrade(null);

        Response response = restApi().isAccountDataBanned(TRADE_ID);

        assertThat(response.getStatus()).isEqualTo(Response.Status.OK.getStatusCode());
        assertThat(response.getEntity()).isEqualTo(new AccountDataBannedResponse(false));
        verify(bisqEasyService, never()).isAccountDataBanned(any());
    }

    @Test
    void accountDataBannedReturnsInternalErrorWhenTheLookupFails() {
        when(bisqEasyTradeService.findOpenTrade(TRADE_ID)).thenThrow(new RuntimeException("boom"));

        Response response = restApi().isAccountDataBanned(TRADE_ID);

        assertThat(response.getStatus()).isEqualTo(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode());
        assertThat(response.getEntity()).isEqualTo(Map.of("error", "An unexpected error occurred"));
    }

    @Test
    void accountDataBannedReturnsNotFoundForAnUnknownTrade() {
        when(bisqEasyTradeService.findOpenTrade(TRADE_ID)).thenReturn(Optional.empty());

        Response response = restApi().isAccountDataBanned(TRADE_ID);

        assertThat(response.getStatus()).isEqualTo(Response.Status.NOT_FOUND.getStatusCode());
        assertThat(response.getEntity()).isEqualTo("Trade not found for ID " + TRADE_ID);
    }

    @Test
    void cancelTradeEventSendsTheCancelledTradeLogMessage() {
        givenOpenTradeWithChannel();

        processTradeEvent(TradeEventTypeDto.CANCEL_TRADE);

        verify(openTradeChannelService()).sendTradeLogMessage(
                Res.encode("bisqEasy.openTrades.tradeLogMessage.cancelled", USER_NAME), channel);
    }

    @Test
    void cancelTradeEventCancelsTheTrade() {
        givenOpenTradeWithChannel();

        Response response = processTradeEvent(TradeEventTypeDto.CANCEL_TRADE);

        assertThat(response.getStatus()).isEqualTo(Response.Status.NO_CONTENT.getStatusCode());
        verify(bisqEasyTradeService).cancelTrade(openTrade);
        verify(bisqEasyTradeService, never()).rejectTrade(any());
    }

    @Test
    void cancelTradeEventCancelsTheTradeWhenTheTradeLogMessageFails() {
        givenOpenTradeWithChannel();
        givenTradeLogMessageFails();

        Response response = processTradeEvent(TradeEventTypeDto.CANCEL_TRADE);

        assertThat(response.getStatus()).isEqualTo(Response.Status.NO_CONTENT.getStatusCode());
        verify(bisqEasyTradeService).cancelTrade(openTrade);
    }

    @Test
    void rejectTradeEventSendsTheRejectedTradeLogMessage() {
        givenOpenTradeWithChannel();

        processTradeEvent(TradeEventTypeDto.REJECT_TRADE);

        verify(openTradeChannelService()).sendTradeLogMessage(
                Res.encode("bisqEasy.openTrades.tradeLogMessage.rejected", USER_NAME), channel);
    }

    @Test
    void rejectTradeEventRejectsTheTrade() {
        givenOpenTradeWithChannel();

        Response response = processTradeEvent(TradeEventTypeDto.REJECT_TRADE);

        assertThat(response.getStatus()).isEqualTo(Response.Status.NO_CONTENT.getStatusCode());
        verify(bisqEasyTradeService).rejectTrade(openTrade);
        verify(bisqEasyTradeService, never()).cancelTrade(any());
    }

    @Test
    void rejectTradeEventRejectsTheTradeWhenTheTradeLogMessageFails() {
        givenOpenTradeWithChannel();
        givenTradeLogMessageFails();

        Response response = processTradeEvent(TradeEventTypeDto.REJECT_TRADE);

        assertThat(response.getStatus()).isEqualTo(Response.Status.NO_CONTENT.getStatusCode());
        verify(bisqEasyTradeService).rejectTrade(openTrade);
    }

    @Test
    void sellerConfirmBtcSentEventSendsTheTransactionIdLabelInEnglish() {
        givenOpenTradeWithChannel(BitcoinPaymentRail.MAIN_CHAIN);

        processTradeEventInSpanish(TradeEventTypeDto.SELLER_CONFIRM_BTC_SENT, "txid");

        verify(openTradeChannelService()).sendTradeLogMessage(
                Res.encode(PAYMENT_PROOF_LOG_KEY, USER_NAME, "Transaction ID", "txid"), channel);
    }

    @Test
    void sellerConfirmBtcSentEventSendsThePreimageLabelInEnglish() {
        givenOpenTradeWithChannel(BitcoinPaymentRail.LN);

        processTradeEventInSpanish(TradeEventTypeDto.SELLER_CONFIRM_BTC_SENT, "preimage");

        verify(openTradeChannelService()).sendTradeLogMessage(
                Res.encode(PAYMENT_PROOF_LOG_KEY, USER_NAME, "Preimage", "preimage"), channel);
    }

    private void processTradeEventInSpanish(TradeEventTypeDto tradeEventType, String data) {
        try {
            Res.setAndApplyLanguageTag("es");
            processTradeEvent(tradeEventType, data);
        } finally {
            Res.setAndApplyLanguageTag("en");
        }
    }

    private void givenOpenTradeWithChannel() {
        givenOpenTradeWithChannel(BitcoinPaymentRail.MAIN_CHAIN);
    }

    private void givenOpenTradeWithChannel(BitcoinPaymentRail paymentRail) {
        when(channel.getMyUserIdentity().getUserName()).thenReturn(USER_NAME);
        when(openTradeChannelService().findChannelByTradeId(TRADE_ID)).thenReturn(Optional.of(channel));
        // Deep stubs cannot provide the payment rail enum
        BitcoinPaymentMethod paymentMethod = mock(BitcoinPaymentMethod.class);
        doReturn(paymentRail).when(paymentMethod).getPaymentRail();
        when(openTrade.getContract().getBaseSidePaymentMethodSpec().getPaymentMethod()).thenReturn(paymentMethod);
        when(bisqEasyTradeService.findOpenTrade(TRADE_ID)).thenReturn(Optional.of(openTrade));
    }

    private void givenTradeLogMessageFails() {
        when(openTradeChannelService().sendTradeLogMessage(any(), any()))
                .thenReturn(CompletableFuture.failedFuture(new RuntimeException("PEER_BANNED")));
    }

    private Response processTradeEvent(TradeEventTypeDto tradeEventType) {
        return processTradeEvent(tradeEventType, null);
    }

    private Response processTradeEvent(TradeEventTypeDto tradeEventType, String data) {
        AsyncResponse asyncResponse = mock(AsyncResponse.class);
        restApi().processTradeEvent(TRADE_ID, new TradeEventDto(tradeEventType, data), asyncResponse);
        ArgumentCaptor<Response> response = ArgumentCaptor.forClass(Response.class);
        verify(asyncResponse).resume(response.capture());
        return response.getValue();
    }

    private BisqEasyOpenTradeChannelService openTradeChannelService() {
        return chatService.getBisqEasyOpenTradeChannelService();
    }

    private void givenTrade(String paymentAccountData) {
        BisqEasyTrade trade = mock(BisqEasyTrade.class);
        when(trade.getPaymentAccountData()).thenReturn(Optional.ofNullable(paymentAccountData));
        when(bisqEasyTradeService.findOpenTrade(TRADE_ID)).thenReturn(Optional.of(trade));
    }

    private TradeRestApi restApi() {
        TradeService tradeService = mock(TradeService.class);
        when(tradeService.getBisqEasyTradeService()).thenReturn(bisqEasyTradeService);
        return new TradeRestApi(chatService,
                mock(MarketPriceService.class),
                mock(UserService.class, RETURNS_DEEP_STUBS),
                mock(SupportService.class, RETURNS_DEEP_STUBS),
                tradeService,
                mock(ClosedTradeItemsService.class),
                bisqEasyService);
    }

    @Test
    void haltTradingErrorEntityKeepsLegacyErrorTextAndAddsErrorCode() {
        Map<String, String> entity = TradeRestApi.toTradeRestrictedErrorEntity(TradeRestrictedException.haltTrading());

        // Released mobile clients match on the "error" text; the prefix and fragments must not change
        assertThat(entity.get("error"))
                .startsWith("Invalid input: ")
                .contains("Trading is on halt");
        assertThat(entity.get("errorCode")).isEqualTo("HALT_TRADING");
        assertThat(entity).doesNotContainKey("minRequiredVersion");
    }

    @Test
    void minVersionErrorEntityCarriesVersionInTextAndField() {
        Map<String, String> entity =
                TradeRestApi.toTradeRestrictedErrorEntity(TradeRestrictedException.minVersionRequired("2.1.12"));

        assertThat(entity.get("error"))
                .startsWith("Invalid input: ")
                .contains("version 2.1.12 installed")
                .contains("min. version required for trading");
        assertThat(entity.get("errorCode")).isEqualTo("MIN_VERSION_REQUIRED");
        assertThat(entity.get("minRequiredVersion")).isEqualTo("2.1.12");
    }

    @Test
    void makerVersionErrorEntityCarriesVersionOnlyInField() {
        Map<String, String> entity =
                TradeRestApi.toTradeRestrictedErrorEntity(TradeRestrictedException.makerVersionBelowMinRequired("2.1.14"));

        // Released mobile clients read these fragments of the "error" text as a restriction of their own node
        assertThat(entity.get("error"))
                .startsWith("Invalid input: ")
                .doesNotContain("min. version required for trading")
                .doesNotContainPattern("version (\\S+) installed");
        assertThat(entity.get("errorCode")).isEqualTo("MAKER_VERSION_BELOW_MIN_REQUIRED");
        assertThat(entity.get("minRequiredVersion")).isEqualTo("2.1.14");
    }

    @Test
    @SuppressWarnings("unchecked")
    void processTradeEventReturnsStructured400AndSkipsTradeLogMessage() {
        BisqEasyOpenTradeChannelService openTradeChannelService = mock(BisqEasyOpenTradeChannelService.class);
        BisqEasyTradeService bisqEasyTradeService = mock(BisqEasyTradeService.class);
        TradeRestApi restApi = newTradeRestApi(openTradeChannelService, bisqEasyTradeService);

        String tradeId = "trade-1";
        BisqEasyOpenTradeChannel channel = mock(BisqEasyOpenTradeChannel.class, RETURNS_DEEP_STUBS);
        BisqEasyTrade trade = mock(BisqEasyTrade.class);
        BisqEasyContract contract = mock(BisqEasyContract.class);
        BitcoinPaymentMethodSpec paymentMethodSpec = mock(BitcoinPaymentMethodSpec.class);
        BitcoinPaymentMethod paymentMethod = mock(BitcoinPaymentMethod.class);
        when(openTradeChannelService.findChannelByTradeId(tradeId)).thenReturn(Optional.of(channel));
        when(bisqEasyTradeService.findOpenTrade(tradeId)).thenReturn(Optional.of(trade));
        when(trade.getContract()).thenReturn(contract);
        when(contract.getBaseSidePaymentMethodSpec()).thenReturn(paymentMethodSpec);
        when(paymentMethodSpec.getPaymentMethod()).thenReturn(paymentMethod);
        when(paymentMethod.getPaymentRail()).thenReturn(BitcoinPaymentRail.MAIN_CHAIN);

        // The guarded trade action throws because a security manager alert disallows trading.
        doThrow(TradeRestrictedException.minVersionRequired("2.1.12"))
                .when(bisqEasyTradeService).buyerConfirmFiatSent(trade);

        AsyncResponse asyncResponse = mock(AsyncResponse.class);
        TradeEventDto event = new TradeEventDto(TradeEventTypeDto.BUYER_CONFIRM_FIAT_SENT, null);

        restApi.processTradeEvent(tradeId, event, asyncResponse);

        // The restriction surfaces as a structured 400 (not a generic 500) with the machine-readable code.
        ArgumentCaptor<Response> captor = ArgumentCaptor.forClass(Response.class);
        verify(asyncResponse).resume(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(Response.Status.BAD_REQUEST.getStatusCode());
        Map<String, String> entity = (Map<String, String>) captor.getValue().getEntity();
        assertThat(entity.get("errorCode")).isEqualTo("MIN_VERSION_REQUIRED");
        assertThat(entity.get("minRequiredVersion")).isEqualTo("2.1.12");

        // No trade-log message is sent because the action failed before any chat message is emitted.
        verify(openTradeChannelService, never()).sendTradeLogMessage(any(), any());
    }

    @Test
    void processTradeEventReturns400ForRefusedBitcoinPaymentDataAndSkipsTradeLogMessage() {
        BisqEasyOpenTradeChannelService openTradeChannelService = mock(BisqEasyOpenTradeChannelService.class);
        BisqEasyTradeService bisqEasyTradeService = mock(BisqEasyTradeService.class);
        TradeRestApi restApi = newTradeRestApi(openTradeChannelService, bisqEasyTradeService);

        String tradeId = "trade-1";
        BisqEasyOpenTradeChannel channel = mock(BisqEasyOpenTradeChannel.class, RETURNS_DEEP_STUBS);
        BisqEasyTrade trade = mock(BisqEasyTrade.class);
        BisqEasyContract contract = mock(BisqEasyContract.class);
        BitcoinPaymentMethodSpec paymentMethodSpec = mock(BitcoinPaymentMethodSpec.class);
        BitcoinPaymentMethod paymentMethod = mock(BitcoinPaymentMethod.class);
        when(openTradeChannelService.findChannelByTradeId(tradeId)).thenReturn(Optional.of(channel));
        when(bisqEasyTradeService.findOpenTrade(tradeId)).thenReturn(Optional.of(trade));
        when(trade.getContract()).thenReturn(contract);
        when(contract.getBaseSidePaymentMethodSpec()).thenReturn(paymentMethodSpec);
        when(paymentMethodSpec.getPaymentMethod()).thenReturn(paymentMethod);
        when(paymentMethod.getPaymentRail()).thenReturn(BitcoinPaymentRail.MAIN_CHAIN);

        // The buyer's node refuses data which requests another amount than the trade amount.
        String bitcoinPaymentData = "bitcoin:bc1qw508d6qejxtdg4y5r3zarvary0c5xw7kv8f3t4?amount=0.01";
        String refusal = "Bitcoin payment data must not request another amount than the trade amount";
        doThrow(new IllegalArgumentException(refusal))
                .when(bisqEasyTradeService).buyerSendBitcoinPaymentData(trade, bitcoinPaymentData);

        AsyncResponse asyncResponse = mock(AsyncResponse.class);
        TradeEventDto event = new TradeEventDto(TradeEventTypeDto.BUYER_SEND_BITCOIN_PAYMENT_DATA, bitcoinPaymentData);

        restApi.processTradeEvent(tradeId, event, asyncResponse);

        // The refusal surfaces as invalid input (not a generic 500), as at taking an offer.
        ArgumentCaptor<Response> captor = ArgumentCaptor.forClass(Response.class);
        verify(asyncResponse).resume(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(Response.Status.BAD_REQUEST.getStatusCode());
        assertThat(captor.getValue().getEntity()).isEqualTo("Invalid input: " + refusal);

        verify(openTradeChannelService, never()).sendTradeLogMessage(any(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void takeOfferReturnsStructured400WhenTheSellersReputationDoesNotCoverTheAmount() {
        TakeOfferFixture fixture = new TakeOfferFixture();
        fixture.givenMarketPrice();
        // The buyer's node refuses the take because the seller's reputation does not cover the amount
        String refusal = "The seller's reputation score of 0 is too low for the trade amount.";
        fixture.givenTakeRefusedWith(new TradeProtocolException(refusal, TradeProtocolFailure.SELLER_REPUTATION_TOO_LOW));

        Response response = fixture.takeOffer();

        assertThat(response.getStatus()).isEqualTo(Response.Status.BAD_REQUEST.getStatusCode());
        Map<String, String> entity = (Map<String, String>) response.getEntity();
        // Released mobile clients match on the "error" text; it must not change
        assertThat(entity.get("error")).isEqualTo("Invalid input: " + refusal);
        assertThat(entity.get("errorCode")).isEqualTo("SELLER_REPUTATION_TOO_LOW");
        verify(fixture.bisqEasyTradeService, never()).takeOffer(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void takeOfferReturnsStructured400WhenTheMarketPriceIsNotCurrent() {
        TakeOfferFixture fixture = new TakeOfferFixture();
        fixture.givenMarketPrice();
        String refusal = "Market price is outdated. marketPrice=...";
        fixture.givenTakeRefusedWith(new MarketPriceNotCurrentException(refusal));

        Response response = fixture.takeOffer();

        assertThat(response.getStatus()).isEqualTo(Response.Status.BAD_REQUEST.getStatusCode());
        Map<String, String> entity = (Map<String, String>) response.getEntity();
        assertThat(entity.get("error")).isEqualTo("Invalid input: " + refusal);
        assertThat(entity.get("errorCode")).isEqualTo("MARKET_PRICE_NOT_CURRENT");
        verify(fixture.bisqEasyTradeService, never()).takeOffer(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void takeOfferReturnsStructured400WhenNoMarketPriceIsAvailable() {
        TakeOfferFixture fixture = new TakeOfferFixture();

        Response response = fixture.takeOffer();

        assertThat(response.getStatus()).isEqualTo(Response.Status.BAD_REQUEST.getStatusCode());
        Map<String, String> entity = (Map<String, String>) response.getEntity();
        assertThat(entity.get("error")).startsWith("Invalid input: No market price available.");
        assertThat(entity.get("errorCode")).isEqualTo("MARKET_PRICE_NOT_CURRENT");
        verify(fixture.bisqEasyTradeService, never()).takerCreatesProtocol(any(), any(), any(), any(), any(), any(), any(), anyLong());
    }

    @Test
    @SuppressWarnings("unchecked")
    void takeOfferReportsUnknownWhenTheRefusalHasNoFailure() {
        TakeOfferFixture fixture = new TakeOfferFixture();
        fixture.givenMarketPrice();
        fixture.givenTakeRefusedWith(new TradeProtocolException("Refused", null));

        Response response = fixture.takeOffer();

        assertThat(response.getStatus()).isEqualTo(Response.Status.BAD_REQUEST.getStatusCode());
        Map<String, String> entity = (Map<String, String>) response.getEntity();
        assertThat(entity.get("error")).isEqualTo("Invalid input: Refused");
        assertThat(entity.get("errorCode")).isEqualTo("UNKNOWN");
    }

    @Test
    @SuppressWarnings("unchecked")
    void takeOfferReportsTheApiFailureCodeForEveryTradeProtocolFailure() {
        for (TradeProtocolFailure failure : TradeProtocolFailure.values()) {
            TakeOfferFixture fixture = new TakeOfferFixture();
            fixture.givenMarketPrice();
            fixture.givenTakeRefusedWith(new TradeProtocolException("Refused", failure));

            Response response = fixture.takeOffer();

            Map<String, String> entity = (Map<String, String>) response.getEntity();
            assertThat(entity.get("errorCode"))
                    .as("errorCode for %s", failure)
                    .isEqualTo(DtoMappings.TradeProtocolFailureMapping.fromBisq2Model(failure).name());
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void takeOfferKeepsTheTradeRestrictionErrorCode() {
        TakeOfferFixture fixture = new TakeOfferFixture();
        fixture.givenMarketPrice();
        // A TradeRestrictedException is also an IllegalArgumentException; it must not fall into the plain-text branch
        fixture.givenTakeRefusedWith(TradeRestrictedException.haltTrading());

        Response response = fixture.takeOffer();

        assertThat(response.getStatus()).isEqualTo(Response.Status.BAD_REQUEST.getStatusCode());
        Map<String, String> entity = (Map<String, String>) response.getEntity();
        assertThat(entity.get("errorCode")).isEqualTo("HALT_TRADING");
    }

    @Test
    void takeOfferKeepsThePlainTextBodyForOtherInvalidInput() {
        TakeOfferFixture fixture = new TakeOfferFixture();
        fixture.givenMarketPrice();
        fixture.givenTakeRefusedWith(new IllegalArgumentException("Some other refusal"));

        Response response = fixture.takeOffer();

        assertThat(response.getStatus()).isEqualTo(Response.Status.BAD_REQUEST.getStatusCode());
        assertThat(response.getEntity()).isEqualTo("Invalid input: Some other refusal");
    }

    private final class TakeOfferFixture {
        private final BisqEasyOfferbookChannelService offerbookChannelService = mock(BisqEasyOfferbookChannelService.class);
        private final UserIdentityService userIdentityService = mock(UserIdentityService.class);
        private final MarketPriceService marketPriceService = mock(MarketPriceService.class);
        private final BisqEasyTradeService bisqEasyTradeService = mock(BisqEasyTradeService.class);
        private final BisqEasyOffer offer = mock(BisqEasyOffer.class);
        private final TradeRestApi restApi = newTradeRestApi(mock(BisqEasyOpenTradeChannelService.class),
                bisqEasyTradeService,
                offerbookChannelService,
                userIdentityService,
                marketPriceService);

        private TakeOfferFixture() {
            when(offer.getId()).thenReturn("offer-1");
            when(offer.getMarket()).thenReturn(MarketRepository.getUSDBitcoinMarket());
            BisqEasyOfferbookMessage message = mock(BisqEasyOfferbookMessage.class);
            when(message.hasBisqEasyOffer()).thenReturn(true);
            when(message.getBisqEasyOffer()).thenReturn(Optional.of(offer));
            BisqEasyOfferbookChannel channel = mock(BisqEasyOfferbookChannel.class);
            when(channel.getChatMessages()).thenReturn(new ObservableSet<>(List.of(message)));
            when(offerbookChannelService.getChannels()).thenReturn(new ObservableSet<>(List.of(channel)));
            when(userIdentityService.getSelectedUserIdentity()).thenReturn(mock(UserIdentity.class, RETURNS_DEEP_STUBS));
            when(marketPriceService.findMarketPrice(offer.getMarket())).thenReturn(Optional.empty());
        }

        private void givenMarketPrice() {
            MarketPrice marketPrice = mock(MarketPrice.class, RETURNS_DEEP_STUBS);
            when(marketPrice.getPriceQuote().getValue()).thenReturn(100_000_0000L);
            when(marketPriceService.findMarketPrice(offer.getMarket())).thenReturn(Optional.of(marketPrice));
        }

        private void givenTakeRefusedWith(RuntimeException refusal) {
            doThrow(refusal)
                    .when(bisqEasyTradeService).takerCreatesProtocol(any(), any(), any(), any(), any(), any(), any(), anyLong());
        }

        private Response takeOffer() {
            AsyncResponse asyncResponse = mock(AsyncResponse.class);
            TakeOfferRequest request = new TakeOfferRequest("offer-1", 100_000, 1_000_0000, "MAIN_CHAIN", "SEPA");
            restApi.takeOffer(request, asyncResponse);
            ArgumentCaptor<Response> captor = ArgumentCaptor.forClass(Response.class);
            verify(asyncResponse).resume(captor.capture());
            return captor.getValue();
        }
    }

    private TradeRestApi newTradeRestApi(BisqEasyOpenTradeChannelService openTradeChannelService,
                                         BisqEasyTradeService bisqEasyTradeService) {
        return newTradeRestApi(openTradeChannelService,
                bisqEasyTradeService,
                mock(BisqEasyOfferbookChannelService.class),
                mock(UserIdentityService.class),
                mock(MarketPriceService.class));
    }

    private TradeRestApi newTradeRestApi(BisqEasyOpenTradeChannelService openTradeChannelService,
                                         BisqEasyTradeService bisqEasyTradeService,
                                         BisqEasyOfferbookChannelService offerbookChannelService,
                                         UserIdentityService userIdentityService,
                                         MarketPriceService marketPriceService) {
        ChatService chatService = mock(ChatService.class);
        when(chatService.getBisqEasyOfferbookChannelService()).thenReturn(offerbookChannelService);
        when(chatService.getChatChannelSelectionService(ChatChannelDomain.BISQ_EASY_OFFERBOOK))
                .thenReturn(mock(ChatChannelSelectionService.class));
        when(chatService.getBisqEasyOpenTradeChannelService()).thenReturn(openTradeChannelService);
        when(chatService.getLeavePrivateChatManager()).thenReturn(mock(LeavePrivateChatManager.class));

        UserService userService = mock(UserService.class);
        when(userService.getUserIdentityService()).thenReturn(userIdentityService);
        when(userService.getBannedUserService()).thenReturn(mock(BannedUserService.class));

        SupportService supportService = mock(SupportService.class);
        when(supportService.getBisqEasyMediationRequestService()).thenReturn(mock(BisqEasyMediationRequestService.class));

        TradeService tradeService = mock(TradeService.class);
        when(tradeService.getBisqEasyTradeService()).thenReturn(bisqEasyTradeService);

        return new TradeRestApi(chatService,
                marketPriceService,
                userService,
                supportService,
                tradeService,
                mock(ClosedTradeItemsService.class),
                bisqEasyService);
    }

}
