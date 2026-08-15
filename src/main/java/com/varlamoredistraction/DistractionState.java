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

/**
 * How urgent a tracked world is, derived purely from seconds elapsed since its last distraction.
 * <p>
 * The bands exist because the next distraction fires 84-99 seconds after the last one. Below the
 * first threshold the world cannot possibly fire yet, so there is no reason to be standing on it.
 * {@link #IMMINENT} means it may already have fired unseen. Once past the last threshold it
 * certainly has, and since we were not there to witness it the new cycle began at an unknown
 * instant - the counter now carries no information, which is why {@link #MISSED} freezes rather
 * than rolling over.
 */
enum DistractionState
{
	/**
	 * The distraction is running right now - 100% success, auto-pickpocketing, and no reason to be
	 * anywhere else.
	 * <p>
	 * This is the one band whose boundary is deterministic. A distraction ends a fixed interval
	 * after it starts, so the time left in it is a countdown that can be stated exactly; the next
	 * distraction is random across 84-99s and can only be estimated. The panel shows this band as
	 * time remaining rather than time elapsed, because the two numbers mean genuinely different
	 * things and displaying both as a count-up would imply a precision the other bands do not have.
	 */
	ACTIVE,
	/** Plenty of time; safe to be on another world. */
	FRESH,
	/** The window is opening - go now. */
	APPROACHING,
	/** Firing now, or already fired. */
	IMMINENT,
	/** Missed it. Phase is unknown until this world is observed again. */
	MISSED
}
