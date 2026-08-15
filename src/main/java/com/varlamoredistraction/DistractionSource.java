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

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Where a distraction timestamp came from, ordered by how much we trust its precision.
 * <p>
 * {@link #EXACT_LOCAL} is the chat message printing on the tick the distraction begins, so it is
 * accurate to one tick. {@link #CROWD} is another player's exact observation, stamped by the server
 * rather than by their machine, so it is equally precise but second-hand. {@link #APPROXIMATE_LOCAL}
 * is inferred from a distraction that was already running when we arrived, which only bounds the
 * start to somewhere in the preceding ~24 seconds.
 * <p>
 * {@link #ESTIMATED_FROM_END} sits between them. Watching a distraction finish and subtracting its
 * length pins the start to within a couple of seconds - far better than the ~12s of a mid-flight
 * sighting, but still only as good as the configured duration. It needs its own tier because both
 * estimates are otherwise equally ranked, and the end-derived stamp is always the earlier of the
 * two by construction: it subtracts a whole duration where the other subtracts half. Ranking them
 * on merit rather than letting the earliest-wins rule decide keeps a mis-set duration from making
 * the worse estimate beat the better one.
 * <p>
 * Precedence only decides between two readings of the <em>same</em> distraction. A newer reading of
 * a later cycle always wins regardless of source — see {@link DistractionTracker#record}.
 */
@AllArgsConstructor
@Getter
enum DistractionSource
{
	EXACT_LOCAL(0, false, false),
	CROWD(1, true, false),
	ESTIMATED_FROM_END(2, false, true),
	APPROXIMATE_LOCAL(3, false, true);

	/** Lower is more trusted. */
	private final int precedence;

	/** True if this reading came from another player via the sharing service. */
	private final boolean remote;

	/** True if the start was inferred rather than witnessed. Rendered with a leading ~. */
	private final boolean approximate;
}
