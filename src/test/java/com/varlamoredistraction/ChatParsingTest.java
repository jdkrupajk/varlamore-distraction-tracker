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

import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Every string here was copied out of a real client log on 2026-08-15, colour tags included.
 */
public class ChatParsingTest
{
	@Test
	public void theDistractionMessageIsRecognised()
	{
		assertTrue(VarlamoreDistractionPlugin.isDistractionMessage(
			"You notice an urchin distract a wealthy citizen nearby."));
	}

	@Test
	public void colourTagsDoNotDefeatMatching()
	{
		assertTrue(VarlamoreDistractionPlugin.isLateArrivalMessage(
			"<col=ff3045>Your hands are sweaty and keep dropping the items in the Citizen's pockets."));
	}

	@Test
	public void theVerySweatyVariantIsRecognised()
	{
		// Regression: the wiki only documents "hands are sweaty", so the original matcher looked
		// for exactly that and silently missed this wording, seen in game on world 491.
		assertTrue(VarlamoreDistractionPlugin.isLateArrivalMessage(
			"<col=ff3045>Your hands are very sweaty and keep dropping the items in the Citizen's pockets."));
	}

	@Test
	public void bothWordingsAgreeWithEachOther()
	{
		final String plain = "Your hands are sweaty and keep dropping the items in the Citizen's pockets.";
		final String intensified = "Your hands are very sweaty and keep dropping the items in the Citizen's pockets.";

		assertTrue(VarlamoreDistractionPlugin.isLateArrivalMessage(plain));
		assertTrue(VarlamoreDistractionPlugin.isLateArrivalMessage(intensified));
	}

	@Test
	public void theTwoMessagesNeverMatchEachOther()
	{
		final String start = "You notice an urchin distract a wealthy citizen nearby.";
		final String late = "Your hands are sweaty and keep dropping the items in the Citizen's pockets.";

		assertFalse(VarlamoreDistractionPlugin.isLateArrivalMessage(start));
		assertFalse(VarlamoreDistractionPlugin.isDistractionMessage(late));
	}

	@Test
	public void unrelatedMessagesAreIgnored()
	{
		for (String message : new String[]{
			"You pick the citizen's pocket.",
			"You fail to pick the citizen's pocket.",
			"Your hands are cold.",
			"",
		})
		{
			assertFalse(message, VarlamoreDistractionPlugin.isDistractionMessage(message));
			assertFalse(message, VarlamoreDistractionPlugin.isLateArrivalMessage(message));
		}
	}

	@Test
	public void nonBreakingSpacesAreNormalised()
	{
		assertTrue(VarlamoreDistractionPlugin.isDistractionMessage(
			"You notice an urchin distract a\u00A0wealthy citizen nearby."));
	}
}
