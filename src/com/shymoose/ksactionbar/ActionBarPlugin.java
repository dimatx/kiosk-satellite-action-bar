// SPDX-License-Identifier: Apache-2.0
package com.shymoose.ksactionbar;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import me.jxl.kiosk.plugins.KioskPlugin;
import me.jxl.kiosk.plugins.KsTheme;
import me.jxl.kiosk.plugins.OverlayFactory;
import me.jxl.kiosk.plugins.OverlaySpec;
import me.jxl.kiosk.plugins.PluginHost;

/**
 * A bar of Home Assistant controls. Each item follows one entity through KS's live entity feed and
 * calls a Home Assistant service through KS's own connection when tapped, so the plugin never holds
 * a token.
 *
 * Threads: plugin callbacks and command results run on the KS plugin worker and take this object's
 * lock. Entity states and pending taps live in concurrent maps, so the main thread reads them
 * without the lock. The main thread owns the overlay and every view, and catches every exception,
 * because one escaping a listener would end the app.
 */
public final class ActionBarPlugin implements KioskPlugin {
    static final String BAR = "bar";
    static final String MENU = "menu";
    /** An open menu closes after this long without a touch, so a wall panel is not left with a menu up. */
    static final long MENU_TIMEOUT_MS = 30_000;
    /** Space between the bar and an open menu, and between a menu and the other screen edges, in dp. */
    private static final int MENU_GAP = 8;
    private static final int MENU_MARGIN = 12;
    private static final int MENU_TRANSITION_MS = 160;
    private static final int BAR_TRANSITION_MS = 180;
    /** How long a tap waits for Home Assistant to report a change before it stops looking pending. */
    static final long PENDING_MS = 10_000;
    /** Labels and icons are saved back once the entities have reported, not after each one. */
    static final long FILL_DELAY_MS = 1500;
    /** A tap that reaches the bar this late, in ms, is logged. */
    private static final long SLOW_TAP_MS = 150;

    interface Scheduler {
        void post(Runnable task);
        void postDelayed(Runnable task, long delayMs);
        void removeCallbacks(Runnable task);
    }

    private final Scheduler main;
    final ActionViews.Listener taps = new Taps();

    public ActionBarPlugin() {
        this(new Scheduler() {
            private final Handler handler = new Handler(Looper.getMainLooper());
            public void post(Runnable task) { handler.post(task); }
            public void postDelayed(Runnable task, long delayMs) { handler.postDelayed(task, delayMs); }
            public void removeCallbacks(Runnable task) { handler.removeCallbacks(task); }
        });
    }

    ActionBarPlugin(Scheduler main) { this.main = main; }

    private volatile PluginHost host;
    private volatile ActionConfig config = ActionConfig.parse(Collections.<String, Object>emptyMap());
    /** The latest settings, kept so filled-in labels and icons can be saved with everything else. */
    private volatile Map<String, Object> settings = Collections.emptyMap();
    private volatile String path;
    /** The kiosk screen on top, as navigation.view names it, or null when unknown or on an older Kiosk Satellite. */
    private volatile String screenView;
    /** The camera view's ID while one is on top. */
    private volatile String screenId;
    /** A native dashboard's popup or more info dialog on top, or null. */
    private volatile String screenDialog;
    /** How Now Playing is drawn while it is the screen on top, or null. */
    private volatile NowPlaying nowPlaying;
    private int screenRevision;
    private volatile boolean userHidden;
    private volatile boolean collapsed;
    private final Map<String, EntityState> states = new ConcurrentHashMap<>();
    /** Entities with a tap waiting for Home Assistant, to the tap's token. */
    private final Map<String, Integer> pending = new ConcurrentHashMap<>();
    private final AtomicInteger tapTokens = new AtomicInteger();
    private final AtomicBoolean rebuild = new AtomicBoolean();
    private final AtomicBoolean tilesQueued = new AtomicBoolean();
    private final AtomicReference<ActionViews.Root> root = new AtomicReference<>();
    private final Runnable autoCollapse = this::autoCollapse;
    private final Runnable fill = this::fill;
    // Worker-only state.
    private int readRevision;
    private final Set<String> subscribed = new HashSet<>();
    // Main-thread-only state.
    private boolean shown;
    /** Whether this Kiosk Satellite has the views layer, where the bar stays over every page and view. */
    private boolean viewsLayer = true;

    /** Puts an overlay in the views layer, over the Calendar and other pages. Older Kiosk Satellite keeps the dashboard layer. */
    private OverlaySpec layered(OverlaySpec spec) {
        if (viewsLayer) {
            try {
                return spec.layer(OverlaySpec.LAYER_VIEWS);
            } catch (LinkageError olderHost) {
                viewsLayer = false;
            }
        }
        return spec;
    }
    private int reserved;
    private ActionConfig.Edge reservedEdge;
    private int depth;
    private String lastStatus;
    private boolean lastStatusError;
    private final Map<String, String> errors = new LinkedHashMap<>();
    /** The item whose menu is open, or -1. */
    private int openMenu = -1;
    /** Bumped for every menu shown or closed, so a late teardown of an old menu is ignored. */
    private int menuGeneration;
    private ActionViews.MenuView menuView;
    private final Runnable menuTimeout = () -> {
        try { closeMenu(); } catch (RuntimeException error) { log(host, "Could not close the menu", error); }
    };

    @Override
    public synchronized void start(PluginHost host, Map<String, Object> settings) {
        // KS may reuse this object for a new session. Nothing from the old one applies.
        path = null;
        screenView = null;
        screenId = null;
        screenDialog = null;
        nowPlaying = null;
        screenRevision++;
        userHidden = false;
        readRevision++;
        states.clear();
        pending.clear();
        subscribed.clear();
        root.set(null);
        main.post(this::forgetOverlay);
        config = ActionConfig.parse(Collections.<String, Object>emptyMap());
        this.host = host;
        configure(settings);
        try {
            host.subscribe("browser.state");
        } catch (RuntimeException unsupported) {
            issue(host, "browser", "Could not follow page changes, so Hide the bar on cannot work: " + unsupported.getMessage());
        }
        // Hide the bar on screens needs 2026.11.14. Older releases lack the event and the bar never hides there.
        try {
            host.subscribe("navigation.view");
        } catch (RuntimeException | LinkageError unsupported) {
            // Nothing to follow.
        }
        readDashboard();
        readScreen();
    }

    @Override
    public synchronized void configure(Map<String, Object> next) {
        ActionConfig previous = config;
        ActionConfig parsed = ActionConfig.parse(next == null ? Collections.<String, Object>emptyMap() : next);
        settings = next == null ? Collections.<String, Object>emptyMap() : new LinkedHashMap<>(next);
        config = parsed;
        if (parsed.collapse != previous.collapse || previous.items.isEmpty()) {
            collapsed = parsed.collapse == ActionConfig.Collapse.START_COLLAPSED;
        }
        if (host == null) return;
        follow(parsed.entities());
        if (!parsed.sameShape(previous)) rebuild.set(true);
        main.post(this::closeMenu);
        sync();
        pushTiles();
        if (parsed.autoCollapse != previous.autoCollapse) main.post(this::scheduleAutoCollapse);
        report();
        main.removeCallbacks(fill);
        main.postDelayed(fill, FILL_DELAY_MS);
    }

    @Override
    public synchronized void execute(String command, Map<String, Object> arguments) {
        switch (command) {
            case "show": userHidden = false; break;
            case "hide": userHidden = true; break;
            case "toggle": userHidden = !userHidden; break;
            default: throw new IllegalArgumentException("Unknown command: " + command);
        }
        sync();
        report();
    }

    @Override
    public synchronized void onEvent(String event, Map<String, Object> payload) {
        if ("ks.navigation.view".equals(event)) {
            screenRevision++;
            setScreen(payload);
        } else if ("ks.browser.state".equals(event)) {
            readDashboard();
        } else if (event != null && event.startsWith("ks.ha.entity.")) {
            String entity = event.substring("ks.ha.entity.".length());
            if (!subscribed.contains(entity)) return;
            EntityState next = EntityState.parse(payload);
            EntityState known = states.get(entity);
            // Stay optimistic: a resubscribe after the screensaver reports "connecting" for a moment,
            // and the entity is only unavailable once KS or Home Assistant says so.
            if (next.connecting() && known != null && known.usable()) return;
            EntityState before = states.put(entity, next);
            // A pending tap ends when Home Assistant reports anything new for the entity.
            if (before != null && (!Objects.equals(before.state, next.state) || !Objects.equals(before.lastUpdated, next.lastUpdated))) {
                pending.remove(entity);
            }
            pushTiles();
            report();
            main.post(() -> refreshMenu(entity));
            main.removeCallbacks(fill);
            main.postDelayed(fill, FILL_DELAY_MS);
        } else if ("overlay.closed".equals(event) && payload != null && MENU.equals(payload.get("key"))) {
            // A tap outside the menu closed it. Its overlay is gone; only the bookkeeping is left.
            main.post(this::menuClosed);
        }
    }

    @Override
    public synchronized void stop() {
        // KS revokes the host, its subscriptions and the overlay before calling stop.
        host = null;
        readRevision++;
        screenRevision++;
        subscribed.clear();
        pending.clear();
        root.set(null);
        main.post(this::forgetOverlay);
    }

    /** Worker. Follows exactly the entities the bar shows. */
    private void follow(Set<String> wanted) {
        PluginHost current = host;
        for (String entity : new ArrayList<>(subscribed)) {
            if (wanted.contains(entity)) continue;
            subscribed.remove(entity);
            states.remove(entity);
            pending.remove(entity);
            try { current.unsubscribe("ha.entity." + entity); } catch (RuntimeException ignored) {}
        }
        for (String entity : wanted) {
            if (subscribed.contains(entity)) continue;
            try {
                current.subscribe("ha.entity." + entity);
                subscribed.add(entity);
                issue(current, "follow:" + entity, null);
            } catch (RuntimeException error) {
                issue(current, "follow:" + entity, "Could not follow " + entity + ": " + error.getMessage());
            }
        }
    }

    /** Whether the bar belongs on the screen on top, with any popup or more info dialog counted. */
    private boolean shownNow(ActionConfig cfg) {
        NowPlaying playing = nowPlaying;
        return cfg.shownOn(path, screenView, screenId) && !(cfg.hideDialogs && screenDialog != null)
            // Over Now Playing the bar steps aside while it would cover its controls, lyrics or queue.
            && !(playing != null && playing.covers(cfg.edge.name()));
    }

    /** The screen on top changed. */
    private void setScreen(Map<?, ?> state) {
        String next = state == null ? null : text(state.get("view"));
        String nextId = state == null ? null : text(state.get("id"));
        String nextDialog = state == null ? null : text(state.get("dialog"));
        NowPlaying nextPlaying = NowPlaying.from(state);
        if (Objects.equals(next, screenView) && Objects.equals(nextId, screenId) && Objects.equals(nextDialog, screenDialog)
            && Objects.equals(nextPlaying, nowPlaying)) return;
        screenView = next;
        screenId = nextId;
        screenDialog = nextDialog;
        nowPlaying = nextPlaying;
        main.post(this::closeMenu);
        sync();
        report();
    }

    /** Reads the screen on top when the plugin starts. */
    private void readScreen() {
        PluginHost current = host;
        if (current == null) return;
        final int revision = ++screenRevision;
        try {
            current.executeCommand("getNavigationView", Collections.<String, Object>emptyMap(), (ok, data, error) -> {
                synchronized (ActionBarPlugin.this) {
                    if (host != current || revision != screenRevision) return;
                    if (ok && data instanceof Map) setScreen((Map<?, ?>) data);
                }
            });
        } catch (RuntimeException error) {
            // An older Kiosk Satellite has no such read.
        }
    }

    /** Ask KS for the current page. Responses can race, so only the latest request is applied. */
    private void readDashboard() {
        PluginHost current = host;
        if (current == null) return;
        final int revision = ++readRevision;
        try {
            current.executeCommand("getDashboardState", Collections.<String, Object>emptyMap(), (ok, data, error) -> {
                synchronized (ActionBarPlugin.this) {
                    if (revision != readRevision || host != current) return;
                    if (!ok || !(data instanceof Map)) {
                        issue(current, "dashboard", "Could not read the dashboard page: " + error);
                        return;
                    }
                    issue(current, "dashboard", null);
                    String next = text(((Map<?, ?>) data).get("currentPath"));
                    if (!Objects.equals(next, path)) {
                        path = next;
                        main.post(this::closeMenu);
                        sync();
                        report();
                    }
                }
            });
        } catch (RuntimeException error) {
            issue(current, "dashboard", "Could not read the dashboard page: " + error.getMessage());
        }
    }

    /** What every item shows right now. Lock-free, so the main thread can call it. */
    List<Tile> tiles() {
        ActionConfig cfg = config;
        List<Tile> tiles = new ArrayList<>(cfg.items.size());
        for (ActionItem item : cfg.items) {
            EntityState state = states.getOrDefault(item.entity, EntityState.UNKNOWN);
            boolean usable = state.usable();
            boolean active = usable && Actions.active(item.entity, state);
            boolean attention = usable && Actions.attention(item.entity, state);
            boolean waiting = pending.containsKey(item.entity);
            String label = item.displayLabel(state);
            String spoken = label + ", " + (usable ? state.state.replace('_', ' ') : "unavailable");
            tiles.add(new Tile(label, item.displayIcon(state, active), active, attention, waiting, !usable, spoken));
        }
        return tiles;
    }

    /** Coalesces state changes into one redraw on the main thread. */
    private void pushTiles() {
        if (!tilesQueued.compareAndSet(false, true)) return;
        main.post(() -> {
            tilesQueued.set(false);
            try {
                ActionViews.Root view = root.get();
                if (view != null) view.setTiles(tiles());
            } catch (RuntimeException error) {
                log(host, "Could not update the bar", error);
            }
        });
    }

    /** Main thread. A tap: covers and locks open their menu, everything else acts at once. */
    private void tap(int index) {
        ActionConfig cfg = config;
        if (index < 0 || index >= cfg.items.size()) return;
        ActionItem item = cfg.items.get(index);
        EntityState state = states.getOrDefault(item.entity, EntityState.UNKNOWN);
        if (!state.usable()) return;
        if (Actions.hasMenu(item.entity)) {
            if (openMenu == index) closeMenu();
            else openMenu(index);
            return;
        }
        act(item, state, Actions.call(item.entity, state));
    }

    /** Main thread. A long press acts at once on any item, including covers and locks. */
    private boolean hold(int index) {
        ActionConfig cfg = config;
        if (index < 0 || index >= cfg.items.size()) return false;
        ActionItem item = cfg.items.get(index);
        EntityState state = states.getOrDefault(item.entity, EntityState.UNKNOWN);
        if (!state.usable()) return false;
        closeMenu();
        return act(item, state, Actions.call(item.entity, state));
    }

    /**
     * Main thread. Opens a cover's or lock's menu in its own overlay, over its item. Building it does
     * not resize the bar, and KS closes it on a tap anywhere else.
     */
    private void openMenu(int index) {
        PluginHost current = host;
        if (current == null) return;
        ActionConfig cfg = config;
        ActionViews.Root view = root.get();
        int offset = menuOffsetDp(view, new MenuFactory(cfg, index, -1), view == null ? 0 : view.itemOffsetDp(index));
        int barDepth = view == null ? depth : view.depthDp();
        int clear = Math.min(4096, barDepth + MENU_GAP);
        int left = MENU_MARGIN, top = MENU_MARGIN, right = MENU_MARGIN, bottom = MENU_MARGIN;
        switch (cfg.edge) {
            case TOP: top = clear; break;
            case LEFT: left = clear; break;
            case BOTTOM: bottom = clear; break;
            default: right = clear; break;
        }
        OverlaySpec spec = layered(OverlaySpec.at(anchor(cfg)))
            .inset(left, top, right, bottom)
            .offset(cfg.vertical ? 0 : offset, cfg.vertical ? offset : 0)
            .closeOnOutsideTouch(true)
            .enter(OverlaySpec.SCALE).exit(OverlaySpec.FADE).transitionDuration(MENU_TRANSITION_MS);
        // Replacing the overlay at the same key swaps one open menu for another.
        current.showOverlay(MENU, spec, new MenuFactory(cfg, index, ++menuGeneration));
        openMenu = index;
        if (view != null) view.setOpenMenu(index);
        main.removeCallbacks(autoCollapse);
        main.removeCallbacks(menuTimeout);
        main.postDelayed(menuTimeout, MENU_TIMEOUT_MS);
    }

    /** Main thread. Closes the open menu, if any, and lets the bar's auto-hide run again. */
    private void closeMenu() {
        PluginHost current = host;
        boolean open = openMenu >= 0 || menuView != null;
        menuClosed();
        if (!open || current == null) return;
        try { current.hideOverlay(MENU); } catch (RuntimeException error) { log(current, "Could not close the menu", error); }
    }

    /** Main thread. The menu is gone, by a tap outside it, a timeout or a replacement. */
    private void menuClosed() {
        boolean wasOpen = openMenu >= 0 || menuView != null;
        openMenu = -1;
        menuView = null;
        menuGeneration++;
        main.removeCallbacks(menuTimeout);
        ActionViews.Root view = root.get();
        if (view != null) view.setOpenMenu(-1);
        if (wasOpen) scheduleAutoCollapse();
    }

    /** Main thread. Shows the latest state in the open menu, if it belongs to {@code entity}. */
    private void refreshMenu(String entity) {
        ActionConfig cfg = config;
        if (menuView == null || openMenu < 0 || openMenu >= cfg.items.size()) return;
        ActionItem item = cfg.items.get(openMenu);
        if (!item.entity.equals(entity)) return;
        EntityState state = states.getOrDefault(item.entity, EntityState.UNKNOWN);
        menuView.update(Actions.describe(item.entity, state), Actions.choices(item.entity, state), state.position);
        menuView.setStatus(state.usable(), Actions.alarming(item.entity, state));
    }

    /**
     * Main thread. Calls the service once. A tap never retries: a call that timed out may still
     * have reached Home Assistant, and a toggle sent twice cancels itself.
     */
    private boolean act(ActionItem item, EntityState state, Actions.Call call) {
        PluginHost current = host;
        if (current == null || call == null) return false;
        String label = item.displayLabel(state);
        String key = "call:" + item.entity;
        int token = tapTokens.incrementAndGet();
        pending.put(item.entity, token);
        pushTiles();
        main.postDelayed(() -> {
            if (pending.remove(item.entity, token)) pushTiles();
        }, PENDING_MS);
        try {
            current.haCall(call.message(item.entity), (ok, data, error) -> main.post(() -> {
                if (host != current) return;
                if (ok) {
                    errors.remove(key);
                    if (Actions.momentary(item.entity) && pending.remove(item.entity, token)) pushTiles();
                } else {
                    if (pending.remove(item.entity, token)) pushTiles();
                    errors.put(key, "Could not " + call.verb + " " + label + (error == null ? "" : ": " + error));
                }
                reportOnMain();
            }));
            return true;
        } catch (UnsupportedOperationException olderHost) {
            pending.remove(item.entity, token);
            pushTiles();
            errors.put("ha", "Controls need Kiosk Satellite 2026.10.25 or newer.");
            reportOnMain();
            return false;
        } catch (RuntimeException failure) {
            pending.remove(item.entity, token);
            pushTiles();
            errors.put(key, "Could not " + call.verb + " " + label + ": " + failure.getMessage());
            reportOnMain();
            return false;
        }
    }

    /**
     * Main thread. Saves the label and icons the bar picked for items left without them, so the
     * settings page shows what the bar uses. KS does not call configure for the save.
     */
    private void fill() {
        PluginHost current = host;
        if (current == null) return;
        Map<String, Object> values = settings;
        List<Map<String, Object>> filled = ActionItem.filled(values.get("items"), states);
        if (filled == null) return;
        Map<String, Object> next = new LinkedHashMap<>(values);
        next.put("items", filled);
        try {
            current.saveSettings(next);
            settings = next;
        } catch (RuntimeException error) {
            log(current, "Could not save the picked labels and icons", error);
        }
    }

    private void sync() { main.post(this::syncOverlay); }

    /** Main thread. Show, hide or rebuild the overlay. */
    private void syncOverlay() {
        PluginHost current = host;
        if (current == null) return;
        ActionConfig cfg = config;
        boolean visible = !userHidden && shownNow(cfg);
        try {
            if (!visible) {
                closeMenu();
                main.removeCallbacks(autoCollapse);
                if (shown) {
                    current.hideOverlay(BAR);
                    shown = false;
                }
                reserve(0);
                return;
            }
            // Read the flag first, so a first show also clears a pending rebuild.
            boolean replace = rebuild.getAndSet(false);
            if (!shown || replace) {
                closeMenu();
                current.showOverlay(BAR, layered(OverlaySpec.at(anchor(cfg)).closeOnBack(false))
                    .enter(OverlaySpec.FADE).exit(OverlaySpec.FADE).transitionDuration(BAR_TRANSITION_MS), new RootFactory());
                errors.remove("overlay");
                if (depth > 0) reserve(depth);
                shown = true;
                scheduleAutoCollapse();
            }
        } catch (UnsupportedOperationException olderHost) {
            errors.put("overlay", "Native overlays need Kiosk Satellite 2026.10.23 or newer.");
            reportOnMain();
        } catch (RuntimeException error) {
            errors.put("overlay", "Could not update the bar: " + error.getMessage());
            reportOnMain();
        }
    }

    /** Main thread. Restarts the countdown that hides an open bar behind its tab. */
    private void scheduleAutoCollapse() {
        main.removeCallbacks(autoCollapse);
        ActionConfig cfg = config;
        if (shown && host != null && !userHidden && shownNow(cfg) && openMenu < 0
                && !collapsed && cfg.collapse != ActionConfig.Collapse.OFF && cfg.autoCollapse > 0) {
            main.postDelayed(autoCollapse, cfg.autoCollapse * 1000L);
        }
    }

    private void setCollapsed(boolean value) {
        closeMenu();
        collapsed = value && config.collapse != ActionConfig.Collapse.OFF;
        ActionViews.Root view = root.get();
        if (view != null) view.setCollapsed(collapsed);
        scheduleAutoCollapse();
    }

    private void autoCollapse() {
        try {
            if (shown && !collapsed && host != null && openMenu < 0) setCollapsed(true);
        } catch (RuntimeException error) {
            log(host, "Could not hide the bar", error);
        }
    }

    /** Main thread. The overlay went with the old session, so only the bookkeeping is reset. */
    private void forgetOverlay() {
        main.removeCallbacks(autoCollapse);
        main.removeCallbacks(fill);
        main.removeCallbacks(menuTimeout);
        openMenu = -1;
        menuView = null;
        menuGeneration++;
        shown = false;
        depth = 0;
        reserved = 0;
        reservedEdge = null;
        lastStatus = null;
        errors.clear();
    }

    /** Main thread. Keeps the dashboard clear of the bar. Zero gives the space back. */
    private void reserve(int depthDp) {
        PluginHost current = host;
        if (current == null) return;
        ActionConfig cfg = config;
        int amount = cfg.makeRoom ? Math.max(0, depthDp) : 0;
        if (amount == reserved && cfg.edge == reservedEdge) return;
        int left = 0, top = 0, right = 0, bottom = 0;
        switch (cfg.edge) {
            case TOP: top = amount; break;
            case LEFT: left = amount; break;
            case RIGHT: right = amount; break;
            default: bottom = amount; break;
        }
        try {
            current.setContentInsets(left, top, right, bottom);
            reserved = amount;
            reservedEdge = cfg.edge;
        } catch (UnsupportedOperationException | LinkageError olderHost) {
            // Without content insets the bar floats over the dashboard.
        } catch (RuntimeException error) {
            log(current, "Could not make room for the bar", error);
        }
    }

    private static String anchor(ActionConfig cfg) {
        switch (cfg.edge) {
            case TOP: return OverlaySpec.TOP;
            case LEFT: return OverlaySpec.LEFT;
            case BOTTOM: return OverlaySpec.BOTTOM;
            default: return OverlaySpec.RIGHT;
        }
    }

    private void report() { main.post(this::reportOnMain); }

    private void issue(PluginHost current, String key, String message) {
        main.post(() -> {
            if (current == null || host != current) return;
            if (message == null) errors.remove(key);
            else errors.put(key, message);
            reportOnMain();
        });
    }

    /**
     * Main thread. The status line on the plugin page. Empty while everything works, and otherwise
     * says only what needs attention.
     */
    private void reportOnMain() {
        PluginHost current = host;
        if (current == null) return;
        ActionConfig cfg = config;
        StringBuilder text = new StringBuilder();
        boolean error = !cfg.problems.isEmpty() || !errors.isEmpty();
        for (String problem : cfg.problems) text.append(problem).append('\n');
        for (String problem : errors.values()) text.append(problem).append('\n');
        boolean notConfigured = false;
        for (ActionItem item : cfg.items) {
            EntityState state = states.get(item.entity);
            if (state == null) continue;
            if ("missing".equals(state.status)) {
                text.append(item.entity).append(" was not found in Home Assistant.\n");
                error = true;
            } else if ("not_configured".equals(state.status)) {
                notConfigured = true;
            }
        }
        if (notConfigured) {
            text.append("Set up Home Assistant in Kiosk Satellite to use the action bar.\n");
            error = true;
        }
        if (cfg.items.isEmpty()) text.append("Add an item to show the bar.");
        else if (userHidden) text.append("Hidden by the Hide action bar action. Run Show action bar to bring it back.");
        else if (cfg.cameraOnly) {
            if (!shownNow(cfg)) text.append(screenView == null ? "Shows only over camera views, which needs Kiosk Satellite 2026.11.14." : "Shows only over camera views.");
        }
        else if (!cfg.visibleAt(path)) text.append("Hidden on this page, which is listed under Hide the bar on.");
        else if (cfg.hideDialogs && screenDialog != null) text.append("Hidden while a popup is open.");
        else if (cfg.hidesScreen(screenView)) text.append("Hidden on this screen, which is chosen under Hide the bar on.");
        else if (nowPlaying != null && nowPlaying.covers(cfg.edge.name())) text.append("Stepped aside so it does not cover Now Playing.");
        String message = text.toString().trim();
        if (message.length() > 1000) message = message.substring(0, 1000);
        if (message.equals(lastStatus) && error == lastStatusError) return;
        try {
            current.status(message, error);
            lastStatus = message;
            lastStatusError = error;
        } catch (RuntimeException failure) {
            log(current, "Could not report the status", failure);
        }
    }

    private static String text(Object value) { return value instanceof String ? (String) value : null; }

    private static void log(PluginHost current, String what, RuntimeException error) {
        try { if (current != null) current.log(what + ": " + error); } catch (RuntimeException ignored) {}
    }

    /** Touches from the overlay, on the main thread. */
    private final class Taps implements ActionViews.Listener {
        @Override public void onTap(int index) {
            try { tap(index); } catch (RuntimeException error) { log(host, "Tap failed", error); }
        }

        @Override public boolean onHold(int index) {
            try { return hold(index); } catch (RuntimeException error) { log(host, "Long press failed", error); return false; }
        }

        @Override public void onCollapse() {
            try { setCollapsed(true); } catch (RuntimeException error) { log(host, "Could not hide the bar", error); }
        }

        @Override public void onExpand() {
            try { setCollapsed(false); } catch (RuntimeException error) { log(host, "Could not show the bar", error); }
        }

        @Override public void onInteraction() {
            try { scheduleAutoCollapse(); } catch (RuntimeException error) { log(host, "Could not restart auto-hide", error); }
        }

        @Override public void onLatency(long downMs, long upMs) {
            // Only slow deliveries are worth a log line; every tap would flood the KS log.
            long late = Math.max(downMs, upMs);
            if (late < SLOW_TAP_MS) return;
            PluginHost current = host;
            try {
                if (current != null) current.log("Slow tap: Kiosk Satellite delivered it " + late + " ms late");
            } catch (RuntimeException ignored) {}
        }

        @Override public void onDepth(int depthDp) {
            try {
                depth = depthDp;
                if (shown) reserve(depthDp);
            } catch (RuntimeException error) { log(host, "Could not make room for the bar", error); }
        }
    }

    /** Built and destroyed on the main thread, which also owns the menu state. */
    /**
     * Main thread. Where a menu sits along the bar, in dp from the bar's center. A menu opens over
     * its item, unless it is longer than the bar: then it is centered on the bar, so a tall menu
     * beside a short rail hangs evenly around it instead of mostly past one end. The menu is
     * measured from a throwaway copy built by the same factory.
     */
    private int menuOffsetDp(ActionViews.Root view, MenuFactory probe, int itemOffsetDp) {
        if (view == null) return itemOffsetDp;
        try {
            View menu = probe.create(view.getContext(), view.theme());
            int unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
            menu.measure(unspecified, unspecified);
            int length = config.vertical ? menu.getMeasuredHeight() : menu.getMeasuredWidth();
            return length > view.lengthPx() ? 0 : itemOffsetDp;
        } catch (RuntimeException error) {
            return itemOffsetDp;
        }
    }

    private final class MenuFactory implements OverlayFactory {
        private final ActionConfig cfg;
        private final int index;
        private final int generation;

        MenuFactory(ActionConfig cfg, int index, int generation) {
            this.cfg = cfg;
            this.index = index;
            this.generation = generation;
        }

        @Override public View create(Context context, KsTheme theme) {
            ActionItem item = cfg.items.get(index);
            EntityState state = states.getOrDefault(item.entity, EntityState.UNKNOWN);
            ActionViews.MenuListener listener = new ActionViews.MenuListener() {
                    @Override public void onChoice(int choice) {
                        try { menuChoice(index, choice); } catch (RuntimeException error) { log(host, "Menu choice failed", error); }
                    }

                    @Override public void onPosition(int percent) {
                        try { menuPosition(index, percent); } catch (RuntimeException error) { log(host, "Could not move the cover", error); }
                    }

                    @Override public void onMenuTouch() {
                        try { restartMenuTimeout(); } catch (RuntimeException ignored) {}
                    }
                };
            ActionViews.MenuView view = Actions.isList(item.entity)
                ? new ActionViews.ListPanel(context, theme, cfg, item.displayLabel(state), Actions.describe(item.entity, state),
                    Actions.choices(item.entity, state), listener)
                : new ActionViews.MenuPanel(context, theme, cfg, item.displayLabel(state), Actions.describe(item.entity, state),
                    Actions.choices(item.entity, state), state.position, Actions.hasPosition(item.entity, state), listener);
            view.setStatus(state.usable(), Actions.alarming(item.entity, state));
            if (generation == menuGeneration) menuView = view;
            return (View) view;
        }

        @Override public void onThemeChanged(View view, KsTheme theme) {
            ((ActionViews.MenuView) view).restyle(theme);
        }

        @Override public void onDestroy(View view) {
            // Back, a replacement or hideOverlay removed this menu. A newer menu keeps its state.
            if (generation == menuGeneration) menuClosed();
        }
    }

    /** Main thread. A button in the menu of item {@code index} was tapped. It acts once and the menu closes. */
    void menuChoice(int index, int choice) {
        ActionConfig cfg = config;
        if (index < 0 || index >= cfg.items.size()) return;
        ActionItem item = cfg.items.get(index);
        EntityState now = states.getOrDefault(item.entity, EntityState.UNKNOWN);
        List<Actions.Choice> choices = Actions.choices(item.entity, now);
        closeMenu();
        if (choice >= 0 && choice < choices.size() && now.usable()) act(item, now, choices.get(choice).call);
    }

    /** Main thread. The slider in the menu of item {@code index} was released. The menu stays open. */
    void menuPosition(int index, int percent) {
        ActionConfig cfg = config;
        if (index < 0 || index >= cfg.items.size()) return;
        ActionItem item = cfg.items.get(index);
        EntityState now = states.getOrDefault(item.entity, EntityState.UNKNOWN);
        restartMenuTimeout();
        if (now.usable() && Actions.hasPosition(item.entity, now)) act(item, now, Actions.position(percent));
    }

    /** Main thread. A touch in the open menu gives it another full timeout. */
    private void restartMenuTimeout() {
        if (openMenu < 0) return;
        main.removeCallbacks(menuTimeout);
        main.postDelayed(menuTimeout, MENU_TIMEOUT_MS);
    }

    private final class RootFactory implements OverlayFactory {
        @Override public View create(Context context, KsTheme theme) {
            ActionViews.Root view = new ActionViews.Root(context, theme, config, tiles(), collapsed, taps);
            root.set(view);
            // States may have changed while the view was being built.
            view.setTiles(tiles());
            return view;
        }

        @Override public void onThemeChanged(View view, KsTheme theme) {
            ((ActionViews.Root) view).restyle(theme);
        }

        @Override public void onDestroy(View view) {
            root.compareAndSet((ActionViews.Root) view, null);
        }
    }
}
