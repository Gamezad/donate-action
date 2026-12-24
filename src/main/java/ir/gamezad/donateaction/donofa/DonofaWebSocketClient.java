package ir.gamezad.donateaction.donofa;

import com.google.gson.JsonObject;
import ir.gamezad.donateaction.config.PluginConfig;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.logging.Logger;

/**
 * Manages the persistent WebSocket connection to Donofa (Laravel Reverb / Pusher protocol).
 * Uses Java 21's built-in java.net.http.WebSocket with zero external WebSocket dependencies.
 */
public final class DonofaWebSocketClient {

    private final Logger logger;
    private final Consumer<DonationEvent> donationHandler;
    private final HttpClient httpClient;
    private final ScheduledExecutorService scheduler;

    private final AtomicReference<PluginConfig> configRef = new AtomicReference<>();
    private final AtomicReference<ConnectionState> stateRef = new AtomicReference<>(ConnectionState.DISCONNECTED);
    private final AtomicReference<WebSocket> socketRef = new AtomicReference<>();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicInteger reconnectAttempt = new AtomicInteger(0);
    private final AtomicReference<ScheduledFuture<?>> reconnectTaskRef = new AtomicReference<>();

    public DonofaWebSocketClient(Logger logger, Consumer<DonationEvent> donationHandler) {
        this.logger = logger;
        this.donationHandler = donationHandler;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "DonateAction-WebSocket");
            thread.setDaemon(true);
            return thread;
        });
    }

    public ConnectionState getState() {
        return stateRef.get();
    }

    public synchronized void start(PluginConfig config) {
        configRef.set(config);
        running.set(true);
        reconnectAttempt.set(0);
        cancelPendingReconnect();

        if (!config.hasValidApiKey()) {
            stateRef.set(ConnectionState.NO_API_KEY);
            logger.warning("Donofa API key is not configured in config.yml. WebSocket connection skipped.");
            logger.warning("Set 'api-key' in plugins/DonateAction/config.yml and run /donateaction reload.");
            return;
        }

        connectNow();
    }

    public synchronized void restart(PluginConfig newConfig) {
        closeCurrentSocket();
        start(newConfig);
    }

    public synchronized void shutdown() {
        running.set(false);
        cancelPendingReconnect();
        closeCurrentSocket();
        stateRef.set(ConnectionState.DISCONNECTED);
        scheduler.shutdownNow();
    }

    private void connectNow() {
        if (!running.get()) {
            return;
        }
        PluginConfig config = configRef.get();
        if (config == null || !config.hasValidApiKey()) {
            stateRef.set(ConnectionState.NO_API_KEY);
            return;
        }

        URI uri;
        try {
            uri = URI.create(config.buildWebSocketUri());
        } catch (IllegalArgumentException e) {
            logger.severe("Invalid Donofa WebSocket URI: " + e.getMessage());
            stateRef.set(ConnectionState.DISCONNECTED);
            return;
        }

        stateRef.set(ConnectionState.CONNECTING);
        logger.info("Connecting to Donofa WebSocket at " + config.wsHost() + " ...");

        httpClient.newWebSocketBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .buildAsync(uri, new SocketListener(config))
                .whenComplete((ws, error) -> {
                    if (error != null) {
                        logger.warning("Failed to connect to Donofa WebSocket: " + error.getMessage());
                        scheduleReconnect();
                        return;
                    }
                    if (!running.get()) {
                        ws.sendClose(WebSocket.NORMAL_CLOSURE, "Plugin shutdown");
                        return;
                    }
                    socketRef.set(ws);
                });
    }

    private void sendSubscribe(WebSocket ws, PluginConfig config) {
        stateRef.set(ConnectionState.SUBSCRIBING);
        JsonObject data = new JsonObject();
        data.addProperty("channel", "user." + config.apiKey());

        JsonObject message = new JsonObject();
        message.addProperty("event", "pusher:subscribe");
        message.add("data", data);

        ws.sendText(message.toString(), true);
        if (config.debug()) {
            logger.info("[Debug] Sent subscription request for Donofa user channel.");
        }
    }

    private void sendPong(WebSocket ws) {
        JsonObject pong = new JsonObject();
        pong.addProperty("event", "pusher:pong");
        pong.add("data", new JsonObject());
        ws.sendText(pong.toString(), true);
    }

    private void closeCurrentSocket() {
        WebSocket current = socketRef.getAndSet(null);
        if (current != null) {
            try {
                current.sendClose(WebSocket.NORMAL_CLOSURE, "Reconnecting");
            } catch (Exception ignored) {
                current.abort();
            }
        }
    }

    private void cancelPendingReconnect() {
        ScheduledFuture<?> task = reconnectTaskRef.getAndSet(null);
        if (task != null) {
            task.cancel(false);
        }
    }

    private void scheduleReconnect() {
        if (!running.get()) {
            stateRef.set(ConnectionState.DISCONNECTED);
            return;
        }
        PluginConfig config = configRef.get();
        if (config == null || !config.hasValidApiKey()) {
            stateRef.set(ConnectionState.NO_API_KEY);
            return;
        }

        int attempt = reconnectAttempt.getAndIncrement();
        long delaySeconds = Math.min(
                config.reconnectMaxSeconds(),
                (long) config.reconnectInitialSeconds() * (1L << Math.min(attempt, 6))
        );

        stateRef.set(ConnectionState.RECONNECTING);
        logger.info("Reconnecting to Donofa WebSocket in " + delaySeconds + "s (attempt #" + (attempt + 1) + ")...");

        cancelPendingReconnect();
        ScheduledFuture<?> future = scheduler.schedule(this::connectNow, delaySeconds, TimeUnit.SECONDS);
        reconnectTaskRef.set(future);
    }

    private final class SocketListener implements WebSocket.Listener {
        private final PluginConfig config;
        private final StringBuilder textBuffer = new StringBuilder();

        SocketListener(PluginConfig config) {
            this.config = config;
        }

        @Override
        public void onOpen(WebSocket webSocket) {
            if (config.debug()) {
                logger.info("[Debug] WebSocket transport opened; awaiting pusher:connection_established.");
            }
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            textBuffer.append(data);
            if (last) {
                String frame = textBuffer.toString();
                textBuffer.setLength(0);
                handleFrame(webSocket, frame);
            }
            webSocket.request(1);
            return null;
        }

        private void handleFrame(WebSocket webSocket, String frame) {
            if (config.debug()) {
                logger.info("[Debug] WS <- " + frame);
            }

            String eventName = DonationParser.extractEventName(frame);
            if (eventName == null) {
                return;
            }

            switch (eventName) {
                case "pusher:connection_established" -> sendSubscribe(webSocket, config);
                case "pusher_internal:subscription_succeeded" -> {
                    stateRef.set(ConnectionState.CONNECTED);
                    reconnectAttempt.set(0);
                    logger.info("Connected and subscribed to Donofa live donation events!");
                }
                case "pusher:ping" -> sendPong(webSocket);
                case "pusher:error" -> logger.warning("Donofa WebSocket error frame: " + frame);
                default -> DonationParser.parseFrame(frame).ifPresent(donationHandler);
            }
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            if (socketRef.get() == webSocket) {
                socketRef.set(null);
            }
            if (running.get()) {
                logger.warning("Donofa WebSocket closed (code=" + statusCode + ", reason=" + reason + ").");
                scheduleReconnect();
            } else {
                stateRef.set(ConnectionState.DISCONNECTED);
            }
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            if (socketRef.get() == webSocket) {
                socketRef.set(null);
            }
            if (running.get()) {
                logger.warning("Donofa WebSocket error: " + error.getMessage());
                scheduleReconnect();
            } else {
                stateRef.set(ConnectionState.DISCONNECTED);
            }
        }
    }
}
