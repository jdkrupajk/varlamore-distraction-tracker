/*
 * Copyright (c) 2026, Joe Krupa
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.varlamoredistraction;

import com.google.inject.Provides;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.api.ChatMessageType;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.client.Notifier;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.Notification;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.game.WorldService;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.Text;
import net.runelite.client.util.WorldUtil;
import net.runelite.http.api.worlds.World;
import net.runelite.http.api.worlds.WorldResult;

@Slf4j
@PluginDescriptor(
	name = "Varlamore Distraction Tracker",
	description = "Time since the urchin distraction on every world you visit, so you can hop to one "
		+ "that is about to fire",
	tags = {"varlamore", "thieving", "distraction", "wealthy", "citizen", "world", "hop", "pickpocket"}
)
public class VarlamoreDistractionPlugin extends Plugin
{
	/**
	 * Printed on the tick a distraction begins. Lower-cased and tag-stripped before comparison, and
	 * matched as a substring because the trailing punctuation is not worth depending on.
	 */
	static final String DISTRACTION_MESSAGE = "you notice an urchin distract a wealthy citizen";

	/**
	 * Printed when you pickpocket into a distraction you were not present to see start - the game's
	 * penalty for hopping in late. Useless for looting, but it does tell us the world is mid-cycle.
	 * <p>
	 * The game has at least two wordings, "hands are sweaty" and "hands are <b>very</b> sweaty",
	 * only the first of which the wiki documents. Matching from "sweaty" onwards covers both and
	 * survives any further intensifier being inserted before it.
	 */
	static final String LATE_ARRIVAL_MESSAGE = "sweaty and keep dropping";

	private static final String WEALTHY_CITIZEN = "Wealthy citizen";

	private static final int DISPLAY_SWITCHER_MAX_ATTEMPTS = 3;
	private static final long REFRESH_PERIOD_MS = 500L;
	private static final long POLL_PERIOD_MS = 10_000L;

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private WorldService worldService;

	@Inject
	private ScheduledExecutorService executor;

	@Inject
	private VarlamoreDistractionConfig config;

	@Inject
	private DistractionService distractionService;

	@Inject
	private Notifier notifier;

	/**
	 * Guards {@link #tracker}. Distractions are recorded from the client thread while the refresh
	 * task reads snapshots from an executor thread, so the two genuinely overlap.
	 */
	private final Object trackerLock = new Object();
	private final DistractionTracker tracker = new DistractionTracker();

	/** Wealthy citizens currently in the scene, maintained from spawn/despawn rather than by scanning. */
	private final Set<NPC> citizens = new HashSet<>();
	/** Of those, the ones that were distracted as of last tick. */
	private final Set<NPC> distracted = new HashSet<>();
	/** Citizens we have seen idle at least once, so a later transition is a start we witnessed. */
	private final Set<NPC> seenIdle = new HashSet<>();

	/** Last rendered state per world, so a notification fires on the crossing and not every tick. */
	private final Map<Integer, DistractionState> lastStates = new HashMap<>();

	private VarlamoreDistractionPanel panel;
	private NavigationButton navButton;
	private VarlamoreDistractionOverlay overlay;
	private ScheduledFuture<?> refreshTask;

	/** Cached so the refresh task never touches the client from another thread. */
	private volatile int currentWorld;

	private volatile int pendingReport;
	private long lastPollMillis;

	private net.runelite.api.World quickHopTargetWorld;
	private int displaySwitcherAttempts;

	@Provides
	VarlamoreDistractionConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(VarlamoreDistractionConfig.class);
	}

	@Override
	protected void startUp()
	{
		panel = new VarlamoreDistractionPanel(this, config);

		final BufferedImage icon = ImageUtil.loadImageResource(VarlamoreDistractionPlugin.class, "icon.png");
		navButton = NavigationButton.builder()
			.tooltip("Varlamore distractions")
			.icon(icon)
			.priority(7)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);

		overlay = new VarlamoreDistractionOverlay(this, config);
		overlayManager.add(overlay);

		refreshTask = executor.scheduleAtFixedRate(
			this::refresh, 0L, REFRESH_PERIOD_MS, TimeUnit.MILLISECONDS);
	}

	@Override
	protected void shutDown()
	{
		if (refreshTask != null)
		{
			refreshTask.cancel(true);
			refreshTask = null;
		}

		if (navButton != null)
		{
			clientToolbar.removeNavigation(navButton);
			navButton = null;
		}

		if (overlay != null)
		{
			overlayManager.remove(overlay);
			overlay = null;
		}

		panel = null;

		synchronized (trackerLock)
		{
			tracker.clear();
		}

		resetSceneState();
		resetQuickHop();
		lastStates.clear();
		pendingReport = 0;
		lastPollMillis = 0L;
		currentWorld = 0;
	}

	// --- detection ------------------------------------------------------------------------------

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		if (event.getType() != ChatMessageType.GAMEMESSAGE)
		{
			return;
		}

		final String message = event.getMessage();
		final long now = System.currentTimeMillis();

		if (isDistractionMessage(message))
		{
			recordExact(now, "chat");
		}
		else if (isLateArrivalMessage(message) && config.seedApproximate())
		{
			// We know a distraction is running but not when it started - split the difference.
			recordApproximate(now - halfDurationMillis(), "sweaty-hands");
		}
	}

	/** Package-private and static so the wording can be tested without a client. */
	static boolean isDistractionMessage(String rawMessage)
	{
		return normalise(rawMessage).contains(DISTRACTION_MESSAGE);
	}

	static boolean isLateArrivalMessage(String rawMessage)
	{
		return normalise(rawMessage).contains(LATE_ARRIVAL_MESSAGE);
	}

	private static String normalise(String rawMessage)
	{
		// Game messages carry colour tags - the late-arrival one arrives as <col=ff3045>... - and
		// non-breaking spaces turn up in places plain trimming will not catch.
		return Text.removeTags(rawMessage).replace('\u00A0', ' ').toLowerCase(Locale.ROOT);
	}

	@Subscribe
	public void onNpcSpawned(NpcSpawned event)
	{
		final NPC npc = event.getNpc();
		if (WEALTHY_CITIZEN.equals(npc.getName()))
		{
			citizens.add(npc);
		}
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned event)
	{
		final NPC npc = event.getNpc();
		citizens.remove(npc);
		distracted.remove(npc);
		seenIdle.remove(npc);
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		handleQuickHop();
		trackCitizens();
	}

	/**
	 * Watches the small set of tracked citizens for distraction transitions. This is insurance on the
	 * chat message above, and the only way to learn anything about a world we arrived at mid-cycle.
	 */
	private void trackCitizens()
	{
		if (citizens.isEmpty())
		{
			return;
		}

		final long now = System.currentTimeMillis();
		final boolean seed = config.seedApproximate();

		for (NPC npc : citizens)
		{
			final boolean isDistracted = isDistracted(npc);
			final boolean wasDistracted = distracted.contains(npc);

			if (isDistracted && !wasDistracted)
			{
				if (seenIdle.contains(npc))
				{
					// We were already watching this citizen when it became distracted, so this is
					// the start instant itself - as precise as the chat message. In practice the
					// interacting flag lands a tick or two after the chat line, which is why the
					// tracker keeps the earliest reading of a given distraction rather than the
					// latest.
					recordExact(now, "npc-start");
				}
				else if (seed)
				{
					// It was already distracted the first time we saw it. All we know is that it
					// started somewhere in the preceding distraction window.
					recordApproximate(now - halfDurationMillis(), "npc-in-progress");
				}
				distracted.add(npc);
			}
			else if (!isDistracted)
			{
				if (wasDistracted)
				{
					distracted.remove(npc);
					if (seed)
					{
						// Watching it end pins the start far better than watching it run, so this
						// gets a higher trust tier than the other estimates rather than relying on
						// it happening to produce the earliest stamp.
						record(now - config.distractionDuration() * 1000L,
							DistractionSource.ESTIMATED_FROM_END, "npc-end");
					}
				}
				seenIdle.add(npc);
			}
		}
	}

	private static boolean isDistracted(NPC npc)
	{
		if (!npc.isInteracting())
		{
			return false;
		}

		// The urchin has no combat level, which is what separates a distraction from ordinary
		// citizen-on-citizen idle interaction.
		final Actor target = npc.getInteracting();
		return target != null && target.getCombatLevel() == 0;
	}

	private void recordExact(long stampMillis, String via)
	{
		record(stampMillis, DistractionSource.EXACT_LOCAL, via);
	}

	private void recordApproximate(long stampMillis, String via)
	{
		record(stampMillis, DistractionSource.APPROXIMATE_LOCAL, via);
	}

	/**
	 * Returns true only when this reading actually changed what we hold. All three urchins fire at
	 * once and each citizen reports separately, so most readings in a cycle are duplicates of one
	 * already recorded - reporting or logging every one of them would be noise.
	 */
	private boolean record(long stampMillis, DistractionSource source, String via)
	{
		final int world = client.getWorld();
		if (world <= 0)
		{
			return false;
		}

		final boolean applied;
		synchronized (trackerLock)
		{
			applied = tracker.record(world, stampMillis, source);
		}

		if (applied)
		{
			log.debug("Distraction on world {} via {} in region {}", world, via, currentRegion());

			// Queued here, from the same `world` the tracker just recorded. Reading it from the
			// cached currentWorld field instead would be a second source of truth for one value,
			// and since 0 doubles as the "nothing to report" sentinel, any disagreement would stop
			// reports silently rather than failing visibly.
			if (source == DistractionSource.EXACT_LOCAL && config.shareDistractions())
			{
				pendingReport = world;
			}
		}
		else
		{
			log.debug("Ignored {} reading for world {} - already hold a better one", via, world);
		}

		return applied;
	}

	private long halfDurationMillis()
	{
		return config.distractionDuration() * 1000L / 2L;
	}

	private int currentRegion()
	{
		final Player local = client.getLocalPlayer();
		return local == null ? -1 : local.getWorldLocation().getRegionID();
	}

	// --- world state ----------------------------------------------------------------------------

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		final GameState state = event.getGameState();

		if (state == GameState.LOGGED_IN)
		{
			// There is no WorldChanged event; re-reading the world on every LOGGED_IN is the
			// pattern the built-in world hopper uses, and it covers first login too.
			final int world = client.getWorld();
			if (world != currentWorld)
			{
				currentWorld = world;
				resetSceneState();
			}
		}
		else if (state == GameState.HOPPING || state == GameState.LOADING
			|| state == GameState.LOGIN_SCREEN)
		{
			// NPC references do not survive a scene reload, and despawn events are not guaranteed.
			resetSceneState();
		}
	}

	private void resetSceneState()
	{
		citizens.clear();
		distracted.clear();
		seenIdle.clear();
	}

	// --- hopping --------------------------------------------------------------------------------

	/**
	 * Called from the panel on the Swing thread. The world list lookup can block on its first call,
	 * so it runs on the executor, and only the client calls hop back to the client thread.
	 */
	void hopTo(int worldId)
	{
		executor.execute(() -> {
			final WorldResult result = worldService.getWorlds();
			if (result == null)
			{
				log.debug("World list unavailable, cannot hop to {}", worldId);
				return;
			}

			final World world = result.findWorld(worldId);
			if (world == null)
			{
				log.debug("World {} not in the world list", worldId);
				return;
			}

			clientThread.invokeLater(() -> beginHop(world));
		});
	}

	private void beginHop(World world)
	{
		final net.runelite.api.World rsWorld = client.createWorld();
		rsWorld.setActivity(world.getActivity());
		rsWorld.setAddress(world.getAddress());
		rsWorld.setId(world.getId());
		rsWorld.setPlayerCount(world.getPlayers());
		rsWorld.setLocation(world.getLocation());
		rsWorld.setTypes(WorldUtil.toWorldTypes(world.getTypes()));

		if (client.getGameState() == GameState.LOGIN_SCREEN)
		{
			client.changeWorld(rsWorld);
			return;
		}

		// hopToWorld only works once the world switcher interface is loaded, so the actual hop is
		// finished off in handleQuickHop() on a later tick.
		quickHopTargetWorld = rsWorld;
		displaySwitcherAttempts = 0;
	}

	private void handleQuickHop()
	{
		if (quickHopTargetWorld == null)
		{
			return;
		}

		if (client.getWidget(InterfaceID.Worldswitcher.BUTTONS) == null)
		{
			client.openWorldHopper();

			if (++displaySwitcherAttempts >= DISPLAY_SWITCHER_MAX_ATTEMPTS)
			{
				log.debug("Failed to quick-hop after {} attempts", displaySwitcherAttempts);
				resetQuickHop();
			}
		}
		else
		{
			client.hopToWorld(quickHopTargetWorld);
			resetQuickHop();
		}
	}

	private void resetQuickHop()
	{
		quickHopTargetWorld = null;
		displaySwitcherAttempts = 0;
	}

	// --- refresh --------------------------------------------------------------------------------

	private void refresh()
	{
		// scheduleAtFixedRate silently cancels the task if it ever throws, which would freeze the
		// panel with no visible cause. Swallow and log instead.
		try
		{
			final long now = System.currentTimeMillis();
			maybeExchange(now);

			final List<WorldTimer> rows;
			synchronized (trackerLock)
			{
				rows = tracker.snapshot(now, thresholds());
			}

			notifyApproaching(rows);

			final VarlamoreDistractionPanel current = panel;
			if (current != null)
			{
				final int world = currentWorld;
				SwingUtilities.invokeLater(() -> current.update(rows, world));
			}
		}
		catch (Exception e)
		{
			log.debug("Refresh failed", e);
		}
	}

	private void maybeExchange(long now)
	{
		if (!config.shareDistractions())
		{
			return;
		}

		final String url = config.serverUrl();
		if (url == null || url.trim().isEmpty())
		{
			return;
		}

		final int report = pendingReport;
		if (report == 0 && now - lastPollMillis < POLL_PERIOD_MS)
		{
			return;
		}

		lastPollMillis = now;
		pendingReport = 0;

		distractionService.exchange(url.trim(), report == 0 ? null : report, board -> {
			synchronized (trackerLock)
			{
				tracker.mergeCrowd(board);
			}
		});
	}

	/**
	 * Fires once as a world crosses into the approaching band, never repeatedly while it sits
	 * there. The world you are standing on is skipped - you can already see it, and telling you to
	 * hop to where you are is noise.
	 */
	private void notifyApproaching(List<WorldTimer> rows)
	{
		final Notification notification = config.approachingNotification();
		final int here = currentWorld;

		final Set<Integer> live = new HashSet<>();
		for (WorldTimer row : rows)
		{
			live.add(row.getWorld());

			final DistractionState previous = lastStates.put(row.getWorld(), row.getState());
			final boolean crossedIn = row.getState() == DistractionState.APPROACHING
				&& previous != DistractionState.APPROACHING;

			if (crossedIn && row.getWorld() != here && notification.isEnabled())
			{
				notifier.notify(notification, "World " + row.getWorld() + " is due a distraction.");
			}
		}

		// Forget worlds that aged out, so returning to one can alert again.
		lastStates.keySet().retainAll(live);
	}

	private DistractionTracker.Thresholds thresholds()
	{
		return new DistractionTracker.Thresholds(
			config.distractionDuration(),
			config.approachingAt(),
			config.imminentAt(),
			config.missedAt(),
			config.retentionSeconds());
	}

	// --- accessors for the panel and overlay ----------------------------------------------------

	int getCurrentWorld()
	{
		return currentWorld;
	}

	@Nullable
	WorldTimer currentWorldTimer()
	{
		final int world = currentWorld;
		if (world <= 0)
		{
			return null;
		}

		synchronized (trackerLock)
		{
			return tracker.forWorld(world, System.currentTimeMillis(), thresholds());
		}
	}

	OptionalInt bestTarget()
	{
		synchronized (trackerLock)
		{
			return tracker.bestTarget(System.currentTimeMillis(), thresholds());
		}
	}

	List<WorldTimer> currentRows()
	{
		synchronized (trackerLock)
		{
			return new ArrayList<>(tracker.snapshot(System.currentTimeMillis(), thresholds()));
		}
	}

	// --- shared formatting ----------------------------------------------------------------------

	static Color colourFor(DistractionState state, VarlamoreDistractionConfig config)
	{
		switch (state)
		{
			case ACTIVE:
				return config.activeColor();
			case APPROACHING:
				return config.approachingColor();
			case IMMINENT:
				return config.imminentColor();
			case MISSED:
				return config.missedColor();
			case FRESH:
			default:
				return config.freshColor();
		}
	}

	/**
	 * What the right-hand side of a row says.
	 * <p>
	 * While the distraction is running this counts <em>down</em> to the moment it ends, because
	 * that moment is fixed and knowable. Afterwards it counts <em>up</em>, because the only thing
	 * left to say is how long ago it was - the next one is random across 84-99s and no countdown
	 * would be honest. Frozen at "N+" once the distraction has certainly fired unseen, and prefixed
	 * with ~ when the start was inferred rather than witnessed.
	 */
	static String formatElapsed(WorldTimer row, VarlamoreDistractionConfig config)
	{
		final String value;
		switch (row.getState())
		{
			case ACTIVE:
				value = Math.max(0L, config.distractionDuration() - row.getElapsedSeconds()) + "s left";
				break;
			case MISSED:
				value = config.missedAt() + "+";
				break;
			default:
				value = row.getElapsedSeconds() + "s";
				break;
		}

		return row.isApproximate() ? "~" + value : value;
	}
}
