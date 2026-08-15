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

import com.google.gson.Gson;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Talks to the optional sharing service. Only ever sends a world number.
 * <p>
 * Every call is asynchronous and every failure is swallowed after a debug log: if the service is
 * down, over quota, or misconfigured, the plugin simply carries on with locally observed worlds.
 * Nothing here is allowed to be load-bearing.
 * <p>
 * The service stamps distractions with its own clock and reports its current time alongside the
 * board. That matters more than it looks: the colour bands are only 20 seconds wide, so a
 * contributor whose PC clock is half a minute out would poison every row they touched. Converting
 * through the reported offset means only the server's clock is ever compared against itself.
 */
@Slf4j
@Singleton
class DistractionService
{
	private static final MediaType JSON = MediaType.parse("application/json");

	@Inject
	private OkHttpClient okHttpClient;

	@Inject
	private Gson gson;

	/**
	 * Send an observation if we have one, and take the board back either way. The callback runs on
	 * an OkHttp thread, never the client thread.
	 */
	void exchange(String baseUrl, @Nullable Integer reportWorld, Consumer<Map<Integer, Long>> onBoard)
	{
		final HttpUrl base = HttpUrl.parse(baseUrl);
		if (base == null)
		{
			log.debug("Sharing server URL is not a valid URL: {}", baseUrl);
			return;
		}

		final Request.Builder builder = new Request.Builder();
		if (reportWorld == null)
		{
			builder.url(base.newBuilder().addPathSegment("board").build()).get();
		}
		else
		{
			builder.url(base.newBuilder().addPathSegment("report").build())
				.post(RequestBody.create(JSON, gson.toJson(new ReportBody(reportWorld))));
		}

		okHttpClient.newCall(builder.build()).enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, IOException e)
			{
				log.debug("Sharing request failed", e);
			}

			@Override
			public void onResponse(Call call, Response response)
			{
				try (Response closeable = response)
				{
					if (!closeable.isSuccessful() || closeable.body() == null)
					{
						log.debug("Sharing server returned {}", closeable.code());
						return;
					}

					final BoardResponse board =
						gson.fromJson(closeable.body().charStream(), BoardResponse.class);
					if (board == null || board.worlds == null)
					{
						return;
					}

					onBoard.accept(toLocalClock(board));
				}
				catch (Exception e)
				{
					log.debug("Malformed sharing response", e);
				}
			}
		});
	}

	private static Map<Integer, Long> toLocalClock(BoardResponse board)
	{
		// Positive when the server's clock runs ahead of ours. Sampled on arrival, so it carries
		// half the round trip as error - immaterial against a 90 second cycle.
		final long offset = board.now - System.currentTimeMillis();

		final Map<Integer, Long> local = new HashMap<>(board.worlds.size());
		for (Map.Entry<String, Long> entry : board.worlds.entrySet())
		{
			if (entry.getValue() == null)
			{
				continue;
			}

			try
			{
				local.put(Integer.parseInt(entry.getKey()), entry.getValue() - offset);
			}
			catch (NumberFormatException e)
			{
				log.debug("Ignoring non-numeric world key {}", entry.getKey());
			}
		}
		return local;
	}

	private static final class ReportBody
	{
		private final int world;

		private ReportBody(int world)
		{
			this.world = world;
		}
	}

	private static final class BoardResponse
	{
		private long now;
		private Map<String, Long> worlds;
	}
}
