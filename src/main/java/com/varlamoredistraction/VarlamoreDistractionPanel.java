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

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.border.EmptyBorder;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;

/**
 * The sidebar. One row per tracked world, most urgent at the top, click a row to hop to it.
 * <p>
 * Rows are only rebuilt when the ordering changes; otherwise the existing labels are updated in
 * place. At a 500ms refresh a full rebuild every tick would flicker and would fight the user's mouse
 * for hit targets.
 */
class VarlamoreDistractionPanel extends PluginPanel
{
	private final VarlamoreDistractionPlugin plugin;
	private final VarlamoreDistractionConfig config;

	private final JPanel rowContainer = new JPanel();
	private final JLabel emptyLabel = new JLabel();
	private final JLabel hintLabel = new JLabel();

	private final Map<Integer, WorldRow> rowsByWorld = new HashMap<>();
	private List<Integer> lastOrder = new ArrayList<>();

	VarlamoreDistractionPanel(VarlamoreDistractionPlugin plugin, VarlamoreDistractionConfig config)
	{
		super(false);

		this.plugin = plugin;
		this.config = config;

		setLayout(new BorderLayout(0, 6));
		setBorder(new EmptyBorder(10, 10, 10, 10));
		setBackground(ColorScheme.DARK_GRAY_COLOR);

		final JLabel title = new JLabel("Time since distraction");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(Color.WHITE);

		rowContainer.setLayout(new BoxLayout(rowContainer, BoxLayout.Y_AXIS));
		rowContainer.setBackground(ColorScheme.DARK_GRAY_COLOR);

		emptyLabel.setFont(FontManager.getRunescapeSmallFont());
		emptyLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		emptyLabel.setText("<html>No worlds tracked yet.<br>Stand in the bazaar until an urchin "
			+ "distracts a citizen.</html>");

		hintLabel.setFont(FontManager.getRunescapeSmallFont());
		hintLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);

		final JPanel south = new JPanel(new BorderLayout());
		south.setBackground(ColorScheme.DARK_GRAY_COLOR);
		south.add(emptyLabel, BorderLayout.NORTH);
		south.add(hintLabel, BorderLayout.SOUTH);

		add(title, BorderLayout.NORTH);
		add(rowContainer, BorderLayout.CENTER);
		add(south, BorderLayout.SOUTH);
	}

	/**
	 * Called on the Swing thread with an immutable snapshot taken elsewhere - the panel never reads
	 * plugin state itself.
	 */
	void update(List<WorldTimer> allRows, int currentWorld)
	{
		final List<WorldTimer> rows = currentFirst(allRows, currentWorld);

		final List<Integer> order = new ArrayList<>(rows.size());
		for (WorldTimer row : rows)
		{
			order.add(row.getWorld());
		}

		if (!order.equals(lastOrder))
		{
			rebuild(rows);
			lastOrder = order;
		}

		for (WorldTimer row : rows)
		{
			final WorldRow component = rowsByWorld.get(row.getWorld());
			if (component != null)
			{
				component.update(row, row.getWorld() == currentWorld);
			}
		}

		emptyLabel.setVisible(rows.isEmpty());
		hintLabel.setText(hintText());

		revalidate();
		repaint();
	}

	/**
	 * The world you are standing on is pinned to the top regardless of urgency - it is the one row
	 * you look at without hunting for it, and a row that reorders itself under the cursor is a row
	 * you misclick. Everything else keeps the tracker's most-urgent-first order.
	 * <p>
	 * Done here rather than in {@link DistractionTracker} on purpose: which world you are on is a
	 * display concern, and pushing it into the tracker would mean handing it the client's state and
	 * losing the property that makes the tracker testable.
	 */
	private static List<WorldTimer> currentFirst(List<WorldTimer> rows, int currentWorld)
	{
		final List<WorldTimer> ordered = new ArrayList<>(rows.size());
		for (WorldTimer row : rows)
		{
			if (row.getWorld() == currentWorld)
			{
				ordered.add(row);
			}
		}

		for (WorldTimer row : rows)
		{
			if (row.getWorld() != currentWorld)
			{
				ordered.add(row);
			}
		}

		return ordered;
	}

	private String hintText()
	{
		if (config.shareDistractions() && config.serverUrl().trim().isEmpty())
		{
			return "<html><br>Sharing is on but no server is set.</html>";
		}
		return "<html><br>Click a world to hop. Aim to arrive before "
			+ config.approachingAt() + "s.</html>";
	}

	private void rebuild(List<WorldTimer> rows)
	{
		rowContainer.removeAll();
		rowsByWorld.clear();

		for (WorldTimer row : rows)
		{
			final WorldRow component = new WorldRow(row.getWorld());
			rowsByWorld.put(row.getWorld(), component);
			rowContainer.add(component);
		}
	}

	/** One clickable world line: number on the left, elapsed time on the right. */
	private final class WorldRow extends JPanel
	{
		private final JLabel worldLabel = new JLabel();
		private final JLabel timeLabel = new JLabel();
		private boolean current;

		private WorldRow(int world)
		{
			// BorderLayout rather than a two-column grid: "W302 (current)" is much wider than "45s",
			// and an even split clips it.
			setLayout(new BorderLayout(4, 0));
			setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createEmptyBorder(0, 0, 3, 0),
				new EmptyBorder(4, 6, 4, 6)));
			setBackground(ColorScheme.DARKER_GRAY_COLOR);
			setCursor(new Cursor(Cursor.HAND_CURSOR));
			setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));

			worldLabel.setFont(FontManager.getRunescapeSmallFont());
			timeLabel.setFont(FontManager.getRunescapeSmallFont());
			timeLabel.setHorizontalAlignment(SwingConstants.RIGHT);

			add(worldLabel, BorderLayout.WEST);
			add(timeLabel, BorderLayout.EAST);

			addMouseListener(new MouseAdapter()
			{
				@Override
				public void mouseClicked(MouseEvent e)
				{
					plugin.hopTo(world);
				}

				@Override
				public void mouseEntered(MouseEvent e)
				{
					setBackground(ColorScheme.DARK_GRAY_HOVER_COLOR);
				}

				@Override
				public void mouseExited(MouseEvent e)
				{
					setBackground(restingBackground());
				}
			});
		}

		private Color restingBackground()
		{
			return current ? ColorScheme.DARK_GRAY_COLOR : ColorScheme.DARKER_GRAY_COLOR;
		}

		private void update(WorldTimer row, boolean isCurrent)
		{
			if (current != isCurrent)
			{
				current = isCurrent;
				setBackground(restingBackground());
			}

			final String name = "W" + row.getWorld()
				+ (isCurrent ? " (current)" : "")
				+ (row.isRemote() ? " •" : "");
			worldLabel.setText(name);
			worldLabel.setForeground(isCurrent ? Color.WHITE : ColorScheme.LIGHT_GRAY_COLOR);
			worldLabel.setFont(isCurrent
				? FontManager.getRunescapeSmallFont().deriveFont(Font.BOLD)
				: FontManager.getRunescapeSmallFont());

			timeLabel.setText(VarlamoreDistractionPlugin.formatElapsed(row, config));
			timeLabel.setForeground(VarlamoreDistractionPlugin.colourFor(row.getState(), config));

			setToolTipText(tooltip(row, isCurrent));
		}

		private String tooltip(WorldTimer row, boolean isCurrent)
		{
			final StringBuilder sb = new StringBuilder("<html>World ").append(row.getWorld());
			if (isCurrent)
			{
				sb.append(" (you are here)");
			}
			if (row.isRemote())
			{
				sb.append("<br>Reported by another player");
			}
			if (row.isApproximate())
			{
				sb.append("<br>Estimated - not seen from the start");
			}
			if (row.getState() == DistractionState.MISSED)
			{
				sb.append("<br>Fired unseen; return and wait to re-time it");
			}
			return sb.append("</html>").toString();
		}
	}
}
