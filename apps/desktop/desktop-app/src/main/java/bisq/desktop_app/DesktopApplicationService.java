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

package bisq.desktop_app;

import bisq.account.AccountService;
import bisq.api.ApiConfig;
import bisq.api.ApiService;
import bisq.api.web_socket.domain.ClosedTradeItemsService;
import bisq.api.web_socket.domain.OpenTradeItemsService;
import bisq.application.ShutDownHandler;
import bisq.application.State;
import bisq.bisq_easy.BisqEasyService;
import bisq.bonded_roles.BondedRolesService;
import bisq.bonded_roles.release.AppType;
import bisq.bonded_roles.security_manager.alert.AlertNotificationsService;
import bisq.burningman.BurningmanService;
import bisq.chat.ChatService;
import bisq.common.application.DevMode;
import bisq.common.observable.Observable;
import bisq.common.observable.Pin;
import bisq.common.platform.OS;
import bisq.common.util.ExceptionUtil;
import bisq.common.util.StringUtils;
import bisq.contract.ContractService;
import bisq.desktop.ServiceProvider;
import bisq.desktop.webcam.WebcamAppService;
import bisq.evolution.updater.UpdaterService;
import bisq.i18n.Res;
import bisq.identity.IdentityService;
import bisq.java_se.application.JavaSeApplicationService;
import bisq.mu_sig.MuSigService;
import bisq.network.NetworkService;
import bisq.network.NetworkServiceConfig;
import bisq.network.p2p.node.transport.TorTransportService;
import bisq.notifications.NotificationService;
import bisq.notifications.system.OsSpecificNotificationService;
import bisq.offer.OfferService;
import bisq.os_specific.notifications.linux.LinuxNotificationService;
import bisq.os_specific.notifications.osx.OsxNotificationService;
import bisq.os_specific.notifications.other.AwtNotificationService;
import bisq.security.SecurityService;
import bisq.settings.DontShowAgainService;
import bisq.settings.SettingsService;
import bisq.support.SupportService;
import bisq.trade.TradeService;
import bisq.user.UserService;
import bisq.wallet.MockWalletService;
import bisq.wallet.WalletService;
import com.google.common.annotations.VisibleForTesting;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import javax.annotation.Nullable;

import static bisq.common.threading.ExecutorFactory.commonForkJoinPool;
import static java.util.concurrent.CompletableFuture.supplyAsync;

/**
 * Creates domain specific options from program arguments and application options.
 * Creates domain instance with options and optional dependency to other domain objects.
 * Initializes the domain instances according to the requirements of their dependencies either in sequence
 * or in parallel.
 */

@Slf4j
public class DesktopApplicationService extends JavaSeApplicationService {
    public static final long STARTUP_TIMEOUT_SEC = 300;
    public static final long SHUTDOWN_TIMEOUT_SEC = 10;

    @Getter
    private final ServiceProvider serviceProvider;
    @Getter
    private final Observable<String> shutDownErrorMessage = new Observable<>();
    @Getter
    private final Observable<String> startupErrorMessage = new Observable<>();

    private final SecurityService securityService;
    private final Optional<WalletService> walletService;
    private final NetworkService networkService;
    private final IdentityService identityService;
    private final BondedRolesService bondedRolesService;
    private final AccountService accountService;
    private final OfferService offerService;
    private final ContractService contractService;
    private final UserService userService;
    private final ChatService chatService;
    private final SettingsService settingsService;
    private final SupportService supportService;
    private final NotificationService notificationService;
    private final TradeService tradeService;
    private final UpdaterService updaterService;
    private final BisqEasyService bisqEasyService;
    private final AlertNotificationsService alertNotificationsService;
    private final DontShowAgainService dontShowAgainService;
    private final WebcamAppService webcamAppService;
    private final ApiService apiService;
    private final OpenTradeItemsService openTradeItemsService;
    private final ClosedTradeItemsService closedTradeItemsService;
    private final MuSigService muSigService;
    private final BurningmanService burningmanService;
    @Nullable
    private Pin walletPollingPin;
    public DesktopApplicationService(String[] args, ShutDownHandler shutDownHandler) {
        super("desktop", args);

        securityService = new SecurityService(persistenceService, SecurityService.Config.from(getConfig("security")));

        var walletCfg = WalletService.Config.from(getConfig("wallet"), DevMode.isDevMode());
        if (!walletCfg.isEnabled()) {
            walletService = Optional.empty();
        } else if (walletCfg.isMock()) {
            walletService = Optional.of(new MockWalletService(walletCfg, persistenceService));
        } else {
            walletService = Optional.of(new WalletService(walletCfg, persistenceService));
        }

        networkService = new NetworkService(NetworkServiceConfig.from(config.getAppDataDirPath(),
                getConfig("network"), getConfigFile(), getCommandLineConfig()),
                persistenceService,
                securityService.getKeyBundleService(),
                securityService.getHashCashProofOfWorkService(),
                securityService.getEquihashProofOfWorkService(),
                memoryReportService);

        identityService = new IdentityService(persistenceService,
                securityService.getKeyBundleService(),
                networkService);

        bondedRolesService = new BondedRolesService(BondedRolesService.Config.from(getConfig("bondedRoles")),
                getPersistenceService(),
                networkService);

        contractService = new ContractService(securityService);

        userService = new UserService(persistenceService,
                securityService,
                identityService,
                networkService,
                bondedRolesService,
                UserService.Config.from(getConfig("user")));

        accountService = new AccountService(persistenceService, networkService, userService, bondedRolesService);

        settingsService = new SettingsService(persistenceService);

        burningmanService = new BurningmanService(bondedRolesService.getAuthorizedBondedRolesService());

        notificationService = new NotificationService(persistenceService,
                bondedRolesService.getMobileNotificationRelayClient(),
                findSystemNotificationDelegate());

        offerService = new OfferService(networkService, identityService, persistenceService);

        chatService = new ChatService(persistenceService,
                networkService,
                userService,
                settingsService,
                notificationService);

        supportService = new SupportService(SupportService.Config.from(getConfig("support")),
                persistenceService,
                networkService,
                chatService,
                userService,
                bondedRolesService);

        TradeService.Config tradeConfig = TradeService.Config.from(getConfig("trade"));
        tradeService = new TradeService(tradeConfig, networkService, identityService, persistenceService, offerService,
                contractService, supportService, chatService, bondedRolesService, userService, settingsService,
                accountService, burningmanService, AppType.DESKTOP);

        updaterService = new UpdaterService(getConfig(),
                settingsService,
                bondedRolesService.getReleaseNotificationsService(),
                bondedRolesService.getAlertService(),
                AppType.DESKTOP);

        bisqEasyService = new BisqEasyService(persistenceService,
                securityService,
                networkService,
                identityService,
                bondedRolesService,
                accountService,
                offerService,
                contractService,
                userService,
                chatService,
                settingsService,
                supportService,
                notificationService,
                tradeService);

        muSigService = new MuSigService(persistenceService,
                securityService,
                networkService,
                identityService,
                bondedRolesService,
                accountService,
                offerService,
                contractService,
                userService,
                chatService,
                settingsService,
                supportService,
                notificationService,
                tradeService);

        alertNotificationsService = new AlertNotificationsService(settingsService, bondedRolesService.getAlertService(), AppType.DESKTOP);

        dontShowAgainService = new DontShowAgainService(settingsService);
        webcamAppService = new WebcamAppService(config);

        openTradeItemsService = new OpenTradeItemsService(chatService, tradeService, userService);
        closedTradeItemsService = new ClosedTradeItemsService(tradeService, userService);

        ApiConfig apiConfig = ApiConfig.from(getConfig("api"));
        apiService = new ApiService(apiConfig,
                getConfig().getAppDataDirPath(),
                persistenceService,
                securityService,
                networkService,
                userService,
                bondedRolesService,
                chatService,
                supportService,
                tradeService,
                settingsService,
                bisqEasyService,
                openTradeItemsService,
                closedTradeItemsService,
                accountService,
                userService.getReputationService(),
                notificationService.getMobileNotificationService().getDeviceRegistrationService());

        // TODO (refactor, low prio): Not sure if ServiceProvider is still needed as we added BisqEasyService which exposes most of the services.
        serviceProvider = new ServiceProvider(shutDownHandler,
                getConfig(),
                persistenceService,
                securityService,
                walletService,
                networkService,
                identityService,
                bondedRolesService,
                accountService,
                offerService,
                contractService,
                userService,
                chatService,
                settingsService,
                supportService,
                notificationService,
                tradeService,
                updaterService,
                bisqEasyService,
                muSigService,
                alertNotificationsService,
                dontShowAgainService,
                webcamAppService,
                memoryReportService,
                apiService);
    }

    @Override
    public CompletableFuture<Boolean> initialize() {
        // Move initialization work off the current thread and use ExecutorFactory.commonForkJoinPool() instead.
        return supplyAsync(() -> memoryReportService.initialize()
                .thenCompose(result -> securityService.initialize())
                .thenCompose(result -> {
                    setState(State.INITIALIZE_NETWORK);
                    return networkService.initialize();
                })
                .thenCompose(result -> walletService
                        .map(walletService -> {
                            setState(State.INITIALIZE_WALLET);
                            return walletService.initialize().thenApply(initialized -> {
                                // The wallet UI exists only with MuSig activated, so the daemon is polled only then.
                                // The service's flag is the effective one: dev mode and the saved setting.
                                walletPollingPin = muSigService.getMuSigActivated().addObserver(activated -> {
                                    if (activated) {
                                        walletService.startPolling();
                                    } else {
                                        walletService.stopPolling();
                                    }
                                });
                                return initialized;
                            });
                        })
                        .orElseGet(() -> CompletableFuture.completedFuture(true)))
                .thenCompose(result -> {
                    setState(State.INITIALIZE_SERVICES);
                    return identityService.initialize();
                })
                .thenCompose(result -> bondedRolesService.initialize())
                .thenCompose(result -> contractService.initialize())
                .thenCompose(result -> userService.initialize())
                .thenCompose(result -> accountService.initialize())
                .thenCompose(result -> settingsService.initialize())
                .thenCompose(result -> burningmanService.initialize())
                .thenCompose(result -> offerService.initialize())
                .thenCompose(result -> chatService.initialize())
                .thenCompose(result -> notificationService.initialize())
                .thenCompose(result -> supportService.initialize())
                .thenCompose(result -> tradeService.initialize())
                .thenCompose(result -> updaterService.initialize())
                .thenCompose(result -> bisqEasyService.initialize())
                .thenCompose(result -> muSigService.initialize())
                .thenCompose(result -> alertNotificationsService.initialize())
                .thenCompose(result -> dontShowAgainService.initialize())
                .thenCompose(result -> webcamAppService.initialize())
                .thenCompose(result -> openTradeItemsService.initialize())
                .thenCompose(result -> closedTradeItemsService.initialize())
                .thenCompose(result -> apiService.initialize())
                .orTimeout(STARTUP_TIMEOUT_SEC, TimeUnit.SECONDS)
                .handle((result, throwable) -> {
                    if (throwable == null) {
                        if (result != null && result) {
                            setState(State.APP_INITIALIZED);
                            log.info("ApplicationService initialized");
                            return true;
                        } else {
                            startupErrorMessage.set("Initializing applicationService failed with result=false");
                            log.error(startupErrorMessage.get());
                        }
                    } else {
                        log.error("Initializing applicationService failed", throwable);
                        startupErrorMessage.set(getStartupErrorMessage(throwable));
                    }
                    setState(State.FAILED);
                    return false;
                }), commonForkJoinPool())
                .thenCompose(Function.identity()); // unwrap CompletableFuture
    }

    @Override
    public CompletableFuture<Boolean> shutdown() {
        log.info("shutdown");
        // Move shutdown work off the current thread and use ExecutorFactory.commonForkJoinPool() instead.
        // We shut down services in opposite order as they are initialized
        // In case a shutdown method completes exceptionally we log the error and map the result to `false` to not
        // interrupt the shutdown sequence.
        return supplyAsync(() -> apiService.shutdown().exceptionally(this::logError)
                .thenCompose(result -> closedTradeItemsService.shutdown().exceptionally(this::logError))
                .thenCompose(result -> openTradeItemsService.shutdown().exceptionally(this::logError))
                .thenCompose(result -> webcamAppService.shutdown().exceptionally(this::logError))
                .thenCompose(result -> dontShowAgainService.shutdown().exceptionally(this::logError))
                .thenCompose(result -> alertNotificationsService.shutdown().exceptionally(this::logError))
                .thenCompose(result -> muSigService.shutdown().exceptionally(this::logError))
                .thenCompose(result -> bisqEasyService.shutdown().exceptionally(this::logError))
                .thenCompose(result -> updaterService.shutdown().exceptionally(this::logError))
                .thenCompose(result -> tradeService.shutdown().exceptionally(this::logError))
                .thenCompose(result -> supportService.shutdown().exceptionally(this::logError))
                .thenCompose(result -> notificationService.shutdown().exceptionally(this::logError))
                .thenCompose(result -> chatService.shutdown().exceptionally(this::logError))
                .thenCompose(result -> offerService.shutdown().exceptionally(this::logError))
                .thenCompose(result -> burningmanService.shutdown().exceptionally(this::logError))
                .thenCompose(result -> settingsService.shutdown().exceptionally(this::logError))
                .thenCompose(result -> accountService.shutdown().exceptionally(this::logError))
                .thenCompose(result -> userService.shutdown().exceptionally(this::logError))
                .thenCompose(result -> contractService.shutdown().exceptionally(this::logError))
                .thenCompose(result -> bondedRolesService.shutdown().exceptionally(this::logError))
                .thenCompose(result -> identityService.shutdown().exceptionally(this::logError))
                .thenCompose(result -> networkService.shutdown().exceptionally(this::logError))
                .thenCompose(result -> {
                    if (walletPollingPin != null) {
                        walletPollingPin.unbind();
                        walletPollingPin = null;
                    }
                    return walletService.map(service -> service.shutdown().exceptionally(this::logError))
                            .orElse(CompletableFuture.completedFuture(true));
                })
                .thenCompose(result -> securityService.shutdown().exceptionally(this::logError))
                .thenCompose(result -> memoryReportService.shutdown().exceptionally(this::logError))
                .orTimeout(SHUTDOWN_TIMEOUT_SEC, TimeUnit.SECONDS)
                .handle((result, throwable) -> {
                    if (throwable == null) {
                        if (result != null && result) {
                            log.info("ApplicationService shutdown completed");
                            return true;
                        } else {
                            shutDownErrorMessage.set("Shutdown applicationService failed with result=false");
                            log.error(shutDownErrorMessage.get());
                        }
                    } else {
                        log.error("Shutdown applicationService failed", throwable);
                        shutDownErrorMessage.set(toPopupMessage(ExceptionUtil.getRootCauseMessage(throwable)));
                    }
                    return false;
                }), commonForkJoinPool())
                .thenCompose(Function.identity()); // unwrap CompletableFuture
    }

    private Optional<OsSpecificNotificationService> findSystemNotificationDelegate() {
        try {
            switch (OS.getOS()) {
                case LINUX:
                    return Optional.of(new LinuxNotificationService(config.getAppDataDirPath(), settingsService));
                case MAC_OS:
                    return Optional.of(new OsxNotificationService());
                case WINDOWS:
                    return Optional.of(new AwtNotificationService());
                default:
                case ANDROID:
                    return Optional.empty();
            }
        } catch (Exception e) {
            log.warn("Could not create SystemNotificationDelegate for {}", OS.getOsName());
            return Optional.empty();
        }
    }

    private boolean logError(Throwable throwable) {
        log.error("Exception at shutdown", throwable);
        return false;
    }

    // The refusal of the Tor sandbox for the pluggable transports of the bridges names the configuration of the Tor
    // library. The settings switch for the transports is out of reach after a failed start, so the message names the
    // entries of bisq.conf.
    @VisibleForTesting
    static String getStartupErrorMessage(Throwable throwable) {
        return toPopupMessage(TorTransportService.findPluggableTransportsNotAllowed(throwable)
                .map(transportNames -> getPluggableTransportsNotAllowedMessage(transportNames, OS.isWindows()))
                .orElseGet(() -> ExceptionUtil.getRootCauseMessage(throwable)));
    }

    // The popups of the startup and shutdown errors add a period after the message, in every language. Their report
    // button copies the message into a bug report, so it names the home directory as the log zip does: masked.
    private static String toPopupMessage(String message) {
        String maskedMessage = StringUtils.maskHomeDirectory(message).strip();
        return maskedMessage.endsWith(".") ?
                maskedMessage.substring(0, maskedMessage.length() - 1) :
                maskedMessage;
    }

    @VisibleForTesting
    static String getPluggableTransportsNotAllowedMessage(List<String> transportNames, boolean isWindows) {
        String key = isWindows ?
                "popup.startup.error.torPluggableTransportsNotAllowed.windows" :
                "popup.startup.error.torPluggableTransportsNotAllowed";
        return Res.get(key, String.join(", ", transportNames));
    }
}
