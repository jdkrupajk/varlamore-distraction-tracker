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

import java.awt.Color;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Notification;
import net.runelite.client.config.Range;

@ConfigGroup(VarlamoreDistractionConfig.GROUP)
public interface VarlamoreDistractionConfig extends Config
{
	String GROUP = "varlamore-distraction-tracker";

	/**
	 * The deployed sharing service. Blank would mean sharing is unavailable.
	 * <p>
	 * This is baked in rather than left to the user because a Hub release has to work out of the
	 * box for people who will never open this field. It is effectively permanent once published -
	 * changing it silently drops crowd data for every already-installed copy until they update.
	 */
	String DEFAULT_SERVER_URL = "https://varlamore-distraction.varlamore-distraction-service.workers.dev";

	@ConfigSection(
		name = "Timing",
		description = "When each colour band starts, in seconds since the distraction.",
		position = 10
	)
	String timingSection = "timing";

	@ConfigSection(
		name = "Colors",
		description = "Colors used for each band.",
		position = 90
	)
	String colorSection = "colors";

	@ConfigSection(
		name = "Sharing",
		description = "Optional pooling of distraction timings with other players.",
		position = 50
	)
	String sharingSection = "sharing";

	@ConfigItem(
		keyName = "showOverlay",
		name = "In-game overlay",
		description = "Draw the current world's timer and the best hop target over the game. Off by "
			+ "default so it does not double up with other Varlamore thieving plugins.",
		position = 1
	)
	default boolean showOverlay()
	{
		return false;
	}

	@ConfigItem(
		keyName = "seedApproximate",
		name = "Estimate missed distractions",
		description = "When you arrive on a world during a distraction you did not see start, "
			+ "estimate when it began instead of leaving the world untracked. Estimated rows are "
			+ "marked with a ~ and are always replaced by a real observation.",
		position = 2
	)
	default boolean seedApproximate()
	{
		return true;
	}

	@ConfigItem(
		keyName = "approachingNotification",
		name = "Notify when a world is due",
		description = "Alert when a tracked world you are not standing on crosses the approaching "
			+ "threshold, so you can hop before its distraction fires. Off by default - the plugin "
			+ "sends no notifications at all unless you turn this on.",
		position = 3
	)
	default Notification approachingNotification()
	{
		return Notification.OFF;
	}

	@Range(min = 1, max = 300)
	@ConfigItem(
		keyName = "approachingAt",
		name = "Approaching at",
		description = "Seconds after which a world turns the approaching colour. The next distraction "
			+ "cannot fire before 84s, so this is the point it becomes worth heading back.",
		position = 11,
		section = timingSection
	)
	default int approachingAt()
	{
		return 70;
	}

	@Range(min = 1, max = 300)
	@ConfigItem(
		keyName = "imminentAt",
		name = "Imminent at",
		description = "Seconds after which a world turns the imminent colour - it may already have "
			+ "fired without you.",
		position = 12,
		section = timingSection
	)
	default int imminentAt()
	{
		return 90;
	}

	@Range(min = 1, max = 300)
	@ConfigItem(
		keyName = "missedAt",
		name = "Missed at",
		description = "Seconds after which the timer freezes and shows N+. Past this the distraction "
			+ "has certainly fired unseen, so the count no longer tells you anything.",
		position = 13,
		section = timingSection
	)
	default int missedAt()
	{
		return 99;
	}

	@Range(min = 1, max = 900)
	@ConfigItem(
		keyName = "retentionSeconds",
		name = "Forget after",
		description = "Seconds after which a world is dropped from the list entirely.",
		position = 14,
		section = timingSection
	)
	default int retentionSeconds()
	{
		return 120;
	}

	@Range(min = 1, max = 60)
	@ConfigItem(
		keyName = "distractionDuration",
		name = "Distraction length",
		description = "How long a distraction lasts. Used to work backwards to its start when you "
			+ "watch one end without having seen it begin.",
		position = 15,
		section = timingSection
	)
	default int distractionDuration()
	{
		return 24;
	}

	@ConfigItem(
		keyName = "activeColor",
		name = "Distracted now",
		description = "The distraction is still running - shown as time remaining, not time elapsed.",
		position = 90,
		section = colorSection
	)
	default Color activeColor()
	{
		return Color.GREEN;
	}

	@ConfigItem(
		keyName = "freshColor",
		name = "Fresh",
		description = "Below the approaching threshold - safe to be elsewhere.",
		position = 91,
		section = colorSection
	)
	default Color freshColor()
	{
		return Color.WHITE;
	}

	@ConfigItem(
		keyName = "approachingColor",
		name = "Approaching",
		description = "The window is opening - go now.",
		position = 92,
		section = colorSection
	)
	default Color approachingColor()
	{
		return Color.ORANGE;
	}

	@ConfigItem(
		keyName = "imminentColor",
		name = "Imminent",
		description = "Firing now, or already fired.",
		position = 93,
		section = colorSection
	)
	default Color imminentColor()
	{
		return Color.RED;
	}

	@ConfigItem(
		keyName = "missedColor",
		name = "Missed",
		description = "Frozen at N+ - return to the world and wait for the next one.",
		position = 94,
		section = colorSection
	)
	default Color missedColor()
	{
		return Color.GRAY;
	}

	@ConfigItem(
		keyName = "shareDistractions",
		name = "Share distraction timings",
		description = "Pool distraction timings with other players running this plugin, so you can "
			+ "see worlds you have not visited yourself. Sends only the world number of a "
			+ "distraction you saw - never anything about you or any other player.",
		warning = "This feature submits your IP address to a 3rd-party server not controlled or "
			+ "verified by RuneLite developers",
		position = 51,
		section = sharingSection
	)
	default boolean shareDistractions()
	{
		return false;
	}

	@ConfigItem(
		keyName = "serverUrl",
		name = "Sharing server",
		description = "Base URL of the sharing service. Leave as-is unless you are running your own.",
		position = 52,
		section = sharingSection
	)
	default String serverUrl()
	{
		return DEFAULT_SERVER_URL;
	}
}
