package com.mehrvisuals.visual;

import com.mehrvisuals.MehrVisualsClient;
import com.mehrvisuals.module.impl.VisualPresetModules;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Zero-config cross-platform Now Playing & Media Control service supporting
 * Windows (SMTC), Linux (MPRIS2 over D-Bus), and macOS (AppleScript).
 */
public final class MediaIntegrationService {
	public record MediaTrack(
		String key,
		String title,
		String artist,
		String album,
		String sourceName,
		boolean playing,
		long durationMs,
		long positionMs,
		long fetchedAtNanos,
		BufferedImage artwork,
		int accentRgb
	) {
		public long estimatedPositionMs() {
			if (!playing) {
				return Math.max(0L, positionMs);
			}
			long elapsed = Math.max(0L, (System.nanoTime() - fetchedAtNanos) / 1_000_000L);
			long pos = positionMs + elapsed;
			return durationMs > 0L ? Math.min(durationMs, pos) : pos;
		}
	}

	private enum Platform {
		LINUX, WINDOWS, MACOS, OTHER
	}

	private static final Platform PLATFORM = detectPlatform();
	private static final int ART_CACHE_SIZE = 128;
	private static final int DEFAULT_ACCENT = 0x1DB954;

	private static final HttpClient HTTP = HttpClient.newBuilder()
		.connectTimeout(Duration.ofSeconds(3))
		.followRedirects(HttpClient.Redirect.NORMAL)
		.build();

	private static final Object WIN_LOCK = new Object();
	private static ScheduledExecutorService executor;
	private static volatile MediaTrack currentTrack;

	// Track routing targets for transport & seek actions
	private static volatile String activeLinuxBus = "";
	private static volatile String activeLinuxTrackPath = "";
	private static volatile String activeMacApp = "Spotify";

	// Cached artwork decoded once per unique track/url
	private static String cachedArtKey = "";
	private static BufferedImage cachedArtImage;
	private static int cachedAccentRgb = DEFAULT_ACCENT;

	// Persistent PowerShell WinRT worker on Windows
	private static Process winPsProcess;
	private static BufferedWriter winPsIn;
	private static BufferedReader winPsOut;

	private MediaIntegrationService() {
	}

	private static Platform detectPlatform() {
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		if (os.contains("win")) return Platform.WINDOWS;
		if (os.contains("mac") || os.contains("darwin")) return Platform.MACOS;
		if (os.contains("nux") || os.contains("nix") || os.contains("aix")) return Platform.LINUX;
		return Platform.OTHER;
	}

	public static synchronized void startIfNeeded() {
		if (executor != null) {
			return;
		}
		executor = Executors.newSingleThreadScheduledExecutor(r -> {
			Thread t = new Thread(r, "mehrvisuals-media-poller");
			t.setDaemon(true);
			return t;
		});
		executor.scheduleWithFixedDelay(MediaIntegrationService::pollSafe, 300L, 900L, TimeUnit.MILLISECONDS);
		Runtime.getRuntime().addShutdownHook(new Thread(MediaIntegrationService::shutdownWindowsWorker));
	}

	public static MediaTrack getCurrentTrack() {
		startIfNeeded();
		return currentTrack;
	}

	// =========================================================================
	// Interactive Transport Controls (non-blocking, optimistic UI update)
	// =========================================================================

	public static void togglePlayPause() {
		MediaTrack t = currentTrack;
		if (t != null) {
			currentTrack = new MediaTrack(
				t.key(), t.title(), t.artist(), t.album(), t.sourceName(),
				!t.playing(), t.durationMs(), t.estimatedPositionMs(), System.nanoTime(),
				t.artwork(), t.accentRgb()
			);
		}
		dispatchControl(() -> {
			switch (PLATFORM) {
				case LINUX -> linuxMediaMethod("PlayPause");
				case WINDOWS -> windowsAction("ACT_PLAYPAUSE");
				case MACOS -> macMediaMethod("playpause");
				default -> {}
			}
		});
	}

	public static void nextTrack() {
		dispatchControl(() -> {
			switch (PLATFORM) {
				case LINUX -> linuxMediaMethod("Next");
				case WINDOWS -> windowsAction("ACT_NEXT");
				case MACOS -> macMediaMethod("next track");
				default -> {}
			}
		});
	}

	public static void previousTrack() {
		dispatchControl(() -> {
			switch (PLATFORM) {
				case LINUX -> linuxMediaMethod("Previous");
				case WINDOWS -> windowsAction("ACT_PREV");
				case MACOS -> macMediaMethod("previous track");
				default -> {}
			}
		});
	}

	public static void seekToMs(long targetMs) {
		MediaTrack t = currentTrack;
		long clamped = t != null && t.durationMs() > 0
			? Math.max(0L, Math.min(t.durationMs(), targetMs))
			: Math.max(0L, targetMs);
		long currentEst = t != null ? t.estimatedPositionMs() : clamped;

		if (t != null) {
			currentTrack = new MediaTrack(
				t.key(), t.title(), t.artist(), t.album(), t.sourceName(),
				t.playing(), t.durationMs(), clamped, System.nanoTime(),
				t.artwork(), t.accentRgb()
			);
		}

		dispatchControl(() -> {
			switch (PLATFORM) {
				case LINUX -> linuxSeek(clamped, clamped - currentEst);
				case WINDOWS -> windowsAction("ACT_SEEK:" + (clamped * 10000L));
				case MACOS -> macSeek(clamped);
				default -> {}
			}
		});
	}

	private static void dispatchControl(Runnable action) {
		startIfNeeded();
		executor.execute(() -> {
			try {
				action.run();
				Thread.sleep(110L);
				pollSafe();
			} catch (Exception ignored) {
			}
		});
	}

	// =========================================================================
	// Polling loop
	// =========================================================================

	private static void pollSafe() {
		try {
			VisualPresetModules.DynamicIslandModule mod = MehrVisualsClient.getModuleManager().getDynamicIslandModule();
			if (mod == null || !mod.isEnabled() || !mod.mediaPlayer.getValue()) {
				currentTrack = null;
				shutdownWindowsWorker();
				return;
			}
			boolean spotifyOnly = "Spotify Only".equals(mod.mediaSource.getValue());
			RawTrack raw = switch (PLATFORM) {
				case LINUX -> pollLinuxMpris(spotifyOnly);
				case WINDOWS -> pollWindowsSmtc(spotifyOnly);
				case MACOS -> pollMacOs(spotifyOnly);
				case OTHER -> null;
			};
			if (raw == null || raw.title == null || raw.title.isBlank()) {
				currentTrack = null;
				return;
			}
			String safeArtist = raw.artist != null ? raw.artist : "";
			String safeAlbum = raw.album != null ? raw.album : "";
			String trackKey = (raw.title + "|" + safeArtist + "|" + safeAlbum).trim();
			String artLookupKey = (raw.artRef != null && !raw.artRef.isBlank()) ? raw.artRef : trackKey;

			if (!artLookupKey.equals(cachedArtKey) || (cachedArtImage == null && raw.artBase64 != null && !raw.artBase64.isBlank())) {
				BufferedImage loaded = loadArtwork(raw.artRef, raw.artBase64);
				cachedArtKey = artLookupKey;
				cachedArtImage = loaded;
				cachedAccentRgb = loaded != null ? extractAccentColor(loaded) : DEFAULT_ACCENT;
			}

			currentTrack = new MediaTrack(
				trackKey,
				raw.title.trim(),
				safeArtist.trim(),
				safeAlbum.trim(),
				raw.sourceName != null ? raw.sourceName : "Media",
				raw.playing,
				Math.max(0L, raw.durationMs),
				Math.max(0L, raw.positionMs),
				System.nanoTime(),
				cachedArtImage,
				cachedAccentRgb
			);
		} catch (Exception e) {
			MehrVisualsClient.LOGGER.debug("Media poll tick error", e);
		}
	}

	// =========================================================================
	// LINUX (MPRIS2 over D-Bus)
	// =========================================================================

	private static RawTrack pollLinuxMpris(boolean spotifyOnly) {
		List<String> names = listMprisBusNames();
		if (names.isEmpty()) {
			return pollLinuxPlayerctlFallback(spotifyOnly);
		}

		List<String> ordered = new ArrayList<>();
		for (String n : names) {
			if (isSpotifyIdentifier(n)) ordered.add(n);
		}
		if (!spotifyOnly) {
			for (String n : names) {
				if (!isSpotifyIdentifier(n)) ordered.add(n);
			}
		}

		RawTrack bestPaused = null;
		String bestPausedBus = "";
		for (String bus : ordered) {
			RawTrack parsed = readMprisProperties(bus);
			if (parsed == null || parsed.title == null || parsed.title.isBlank()) {
				continue;
			}
			if (parsed.playing) {
				activeLinuxBus = bus;
				activeLinuxTrackPath = parsed.trackPath != null ? parsed.trackPath : "";
				return parsed;
			}
			if (bestPaused == null) {
				bestPaused = parsed;
				bestPausedBus = bus;
			}
		}
		if (bestPaused != null) {
			activeLinuxBus = bestPausedBus;
			activeLinuxTrackPath = bestPaused.trackPath != null ? bestPaused.trackPath : "";
		}
		return bestPaused;
	}

	private static void linuxMediaMethod(String method) {
		String bus = activeLinuxBus;
		if (bus != null && !bus.isBlank()) {
			String res = runCommand(900,
				"dbus-send", "--session", "--dest=" + bus, "--print-reply",
				"--type=method_call", "/org/mpris/MediaPlayer2", "org.mpris.MediaPlayer2.Player." + method);
			if (res != null) return;
		}
		String pctlMethod = switch (method) {
			case "PlayPause" -> "play-pause";
			case "Next" -> "next";
			case "Previous" -> "previous";
			default -> "";
		};
		if (!pctlMethod.isEmpty()) {
			runCommand(900, "playerctl", pctlMethod);
		}
	}

	private static void linuxSeek(long absMs, long deltaMs) {
		String bus = activeLinuxBus;
		String trackPath = activeLinuxTrackPath;
		if (bus != null && !bus.isBlank()) {
			if (trackPath != null && trackPath.startsWith("/")) {
				String res = runCommand(900,
					"dbus-send", "--session", "--dest=" + bus, "--print-reply",
					"--type=method_call", "/org/mpris/MediaPlayer2",
					"org.mpris.MediaPlayer2.Player.SetPosition",
					"objpath:" + trackPath, "int64:" + (absMs * 1000L));
				if (res != null) return;
			}
			String res = runCommand(900,
				"dbus-send", "--session", "--dest=" + bus, "--print-reply",
				"--type=method_call", "/org/mpris/MediaPlayer2",
				"org.mpris.MediaPlayer2.Player.Seek",
				"int64:" + (deltaMs * 1000L));
			if (res != null) return;
		}
		runCommand(900, "playerctl", "position", String.format(Locale.ROOT, "%.3f", absMs / 1000.0));
	}

	private static List<String> listMprisBusNames() {
		List<String> out = new ArrayList<>();
		String reply = runCommand(1200,
			"dbus-send", "--session", "--dest=org.freedesktop.DBus",
			"--type=method_call", "--print-reply", "/org/freedesktop/DBus",
			"org.freedesktop.DBus.ListNames");
		if (reply == null) return out;

		for (String line : reply.split("\n")) {
			String trimmed = line.trim();
			if (trimmed.startsWith("string \"org.mpris.MediaPlayer2.")) {
				int q1 = trimmed.indexOf('"');
				int q2 = trimmed.lastIndexOf('"');
				if (q1 >= 0 && q2 > q1) {
					out.add(trimmed.substring(q1 + 1, q2));
				}
			}
		}
		return out;
	}

	private static RawTrack readMprisProperties(String busName) {
		String reply = runCommand(1400,
			"dbus-send", "--session", "--dest=" + busName,
			"--type=method_call", "--print-reply", "/org/mpris/MediaPlayer2",
			"org.freedesktop.DBus.Properties.GetAll", "string:org.mpris.MediaPlayer2.Player");
		if (reply == null || reply.isBlank()) return null;

		RawTrack track = new RawTrack();
		track.sourceName = friendlySourceFromBus(busName);
		String currentKey = "";
		boolean inArtistArray = false;
		List<String> artists = new ArrayList<>();

		String[] lines = reply.split("\n");
		for (String rawLine : lines) {
			String line = rawLine.trim();
			if (line.startsWith("dict entry(")) {
				inArtistArray = false;
				currentKey = "";
				continue;
			}
			if (line.startsWith("string \"") && currentKey.isEmpty()) {
				currentKey = extractQuotedString(line);
				continue;
			}
			if ("xesam:artist".equals(currentKey)) {
				if (line.contains("array [") && !line.contains("array []")) {
					inArtistArray = true;
					continue;
				}
				if (inArtistArray) {
					if (line.equals("]")) {
						inArtistArray = false;
						continue;
					}
					if (line.startsWith("string \"")) {
						String a = extractQuotedString(line);
						if (!a.isBlank()) artists.add(a);
					}
				}
			} else if ("PlaybackStatus".equals(currentKey) && line.contains("string \"")) {
				track.playing = "Playing".equalsIgnoreCase(extractQuotedString(line));
				currentKey = "";
			} else if ("Position".equals(currentKey) && (line.contains("int64 ") || line.contains("uint64 "))) {
				track.positionMs = extractLongToken(line) / 1000L;
				currentKey = "";
			} else if ("xesam:title".equals(currentKey) && line.contains("string \"")) {
				track.title = extractQuotedString(line);
				currentKey = "";
			} else if ("xesam:album".equals(currentKey) && line.contains("string \"")) {
				track.album = extractQuotedString(line);
				currentKey = "";
			} else if ("mpris:artUrl".equals(currentKey) && line.contains("string \"")) {
				track.artRef = extractQuotedString(line);
				currentKey = "";
			} else if ("mpris:trackid".equals(currentKey) && line.contains("object path \"")) {
				track.trackPath = extractQuotedString(line);
				currentKey = "";
			} else if ("mpris:length".equals(currentKey) && (line.contains("int64 ") || line.contains("uint64 "))) {
				track.durationMs = extractLongToken(line) / 1000L;
				currentKey = "";
			}
		}
		if (!artists.isEmpty()) {
			track.artist = String.join(", ", artists);
		}
		return track;
	}

	private static String friendlySourceFromBus(String busName) {
		String low = busName.toLowerCase(Locale.ROOT);
		if (low.contains("spotify")) return "Spotify";
		if (low.contains("chromium") || low.contains("chrome") || low.contains("brave") || low.contains("firefox")) return "Browser";
		if (low.contains("vlc")) return "VLC";
		return "Media";
	}

	private static RawTrack pollLinuxPlayerctlFallback(boolean spotifyOnly) {
		String[] cmd = spotifyOnly
			? new String[]{"playerctl", "-p", "spotify,spotifyd,spotify_player,ncspot", "metadata", "--format", "{{status}}\t{{title}}\t{{artist}}\t{{album}}\t{{mpris:artUrl}}\t{{mpris:length}}\t{{position}}"}
			: new String[]{"playerctl", "metadata", "--format", "{{status}}\t{{title}}\t{{artist}}\t{{album}}\t{{mpris:artUrl}}\t{{mpris:length}}\t{{position}}"};
		String res = runCommand(1200, cmd);
		if (res == null || res.isBlank()) return null;
		String[] p = res.trim().split("\t", -1);
		if (p.length < 7) return null;
		RawTrack t = new RawTrack();
		t.sourceName = spotifyOnly ? "Spotify" : "Media";
		t.playing = "Playing".equalsIgnoreCase(p[0].trim());
		t.title = p[1];
		t.artist = p[2];
		t.album = p[3];
		t.artRef = p[4];
		t.durationMs = parseLongSafe(p[5]) / 1000L;
		t.positionMs = parseLongSafe(p[6]) / 1000L;
		return t;
	}

	// =========================================================================
	// WINDOWS (Persistent PowerShell WinRT SMTC worker + Transport Controls)
	// =========================================================================

	private static final String WIN_SMTC_BOOTSTRAP =
		"$OutputEncoding = [System.Text.Encoding]::UTF8; " +
		"[Console]::OutputEncoding = [System.Text.Encoding]::UTF8; " +
		"Add-Type -AssemblyName System.Runtime.WindowsRuntime; " +
		"$asTaskGeneric = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]; " +
		"function Await($WinRtTask, $ResultType) { $netTask = $asTaskGeneric.MakeGenericMethod($ResultType).Invoke($null, @($WinRtTask)); $netTask.Wait(1200) | Out-Null; if ($netTask.IsCompletedSuccessfully) { return $netTask.Result } return $null }; " +
		"$mgrType = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows.Media.Control, ContentType=WindowsRuntime]; " +
		"$propsType = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties, Windows.Media.Control, ContentType=WindowsRuntime]; " +
		"$streamType = [Windows.Storage.Streams.IRandomAccessStreamWithContentType, Windows.Storage.Streams, ContentType=WindowsRuntime]; " +
		"$mgr = $null; $lastArtKey = ''; $lastSession = $null; " +
		"while (($cmd = [Console]::In.ReadLine()) -ne $null) { " +
		"  try { " +
		"    if ($cmd.StartsWith('ACT_')) { " +
		"      if ($lastSession -ne $null) { " +
		"        if ($cmd -eq 'ACT_PLAYPAUSE') { $null = Await ($lastSession.TryTogglePlayPauseAsync()) ([bool]) } " +
		"        elseif ($cmd -eq 'ACT_NEXT') { $null = Await ($lastSession.TrySkipNextAsync()) ([bool]) } " +
		"        elseif ($cmd -eq 'ACT_PREV') { $null = Await ($lastSession.TrySkipPreviousAsync()) ([bool]) } " +
		"        elseif ($cmd.StartsWith('ACT_SEEK:')) { $ticks = [long]$cmd.Substring(9); $null = Await ($lastSession.TryChangePlaybackPositionAsync($ticks)) ([bool]) } " +
		"      } " +
		"      Write-Output \"MV`tOK\"; continue " +
		"    } " +
		"    $onlySpotify = ($cmd -eq 'SPOTIFY'); " +
		"    if ($mgr -eq $null) { $mgr = Await ($mgrType::RequestAsync()) $mgrType } " +
		"    $best = $null; " +
		"    if ($mgr -ne $null) { " +
		"      $sessions = $mgr.GetSessions(); " +
		"      $candidates = @(); " +
		"      foreach ($s in $sessions) { " +
		"        $id = $s.SourceAppUserModelId; " +
		"        $isSp = ($id -match 'spotify'); " +
		"        if ($onlySpotify -and -not $isSp) { continue } " +
		"        $pb = $s.GetPlaybackInfo(); $st = if ($pb) { [int]$pb.PlaybackStatus } else { 0 }; " +
		"        $score = 0; if ($st -eq 4) { $score += 100 }; if ($isSp) { $score += 50 }; if ($st -eq 5) { $score += 10 }; " +
		"        $candidates += [PSCustomObject]@{ Score = $score; Session = $s; Status = $st; IsSpotify = $isSp }; " +
		"      } " +
		"      if ($candidates.Count -gt 0) { $best = ($candidates | Sort-Object Score -Descending)[0] } " +
		"    } " +
		"    if ($best -ne $null) { " +
		"      $lastSession = $best.Session; " +
		"      $mp = Await ($lastSession.TryGetMediaPropertiesAsync()) $propsType; " +
		"      $tl = $lastSession.GetTimelineProperties(); " +
		"      $title = if ($mp -and $mp.Title) { $mp.Title -replace \"`t|`r|`n\",' ' } else { '' }; " +
		"      $artist = if ($mp -and $mp.Artist) { $mp.Artist -replace \"`t|`r|`n\",' ' } else { '' }; " +
		"      $album = if ($mp -and $mp.AlbumTitle) { $mp.AlbumTitle -replace \"`t|`r|`n\",' ' } else { '' }; " +
		"      $src = if ($best.IsSpotify) { 'Spotify' } else { 'Media' }; " +
		"      $dur = if ($tl) { [long]$tl.EndTime.TotalMilliseconds } else { 0 }; " +
		"      $pos = if ($tl) { [long]$tl.Position.TotalMilliseconds } else { 0 }; " +
		"      $play = if ($best.Status -eq 4) { '1' } else { '0' }; " +
		"      $artB64 = ''; $artKey = \"$title|$artist|$album\"; " +
		"      if ($title -ne '' -and $artKey -ne $lastArtKey -and $mp.Thumbnail -ne $null) { " +
		"        try { " +
		"          $st = Await ($mp.Thumbnail.OpenReadAsync()) $streamType; " +
		"          if ($st -ne $null) { " +
		"            $netStream = [System.IO.WindowsRuntimeStreamExtensions]::AsStreamForRead($st); " +
		"            $ms = New-Object System.IO.MemoryStream; $netStream.CopyTo($ms); " +
		"            $artB64 = [Convert]::ToBase64String($ms.ToArray()); " +
		"            $ms.Dispose(); $netStream.Dispose(); $st.Dispose(); " +
		"            $lastArtKey = $artKey; " +
		"          } " +
		"        } catch {} " +
		"      } " +
		"      Write-Output (\"MV`t$play`t$title`t$artist`t$album`t$dur`t$pos`t$src`t$artB64\") " +
		"    } else { Write-Output \"MV`tNONE\" } " +
		"  } catch { Write-Output \"MV`tNONE\" } " +
		"}";

	private static RawTrack pollWindowsSmtc(boolean spotifyOnly) {
		synchronized (WIN_LOCK) {
			try {
				ensureWindowsWorker();
				if (winPsIn == null || winPsOut == null) return null;
				winPsIn.write(spotifyOnly ? "SPOTIFY\n" : "ALL\n");
				winPsIn.flush();
				String line = winPsOut.readLine();
				if (line == null) {
					shutdownWindowsWorker();
					return null;
				}
				if (!line.startsWith("MV\t") || line.equals("MV\tNONE")) {
					return null;
				}
				// Format: MV\tplay\ttitle\tartist\talbum\tdur\tpos\tsrc\tartB64
				String[] parts = line.split("\t", 9);
				if (parts.length < 8) return null;
				RawTrack t = new RawTrack();
				t.playing = "1".equals(parts[1]);
				t.title = parts[2];
				t.artist = parts[3];
				t.album = parts[4];
				t.durationMs = parseLongSafe(parts[5]);
				t.positionMs = parseLongSafe(parts[6]);
				t.sourceName = parts[7];
				if (parts.length >= 9 && !parts[8].isBlank()) {
					t.artBase64 = parts[8].trim();
				}
				return t;
			} catch (Exception e) {
				shutdownWindowsWorker();
				return null;
			}
		}
	}

	private static void windowsAction(String cmd) {
		synchronized (WIN_LOCK) {
			try {
				ensureWindowsWorker();
				if (winPsIn == null || winPsOut == null) return;
				winPsIn.write(cmd + "\n");
				winPsIn.flush();
				winPsOut.readLine();
			} catch (Exception e) {
				shutdownWindowsWorker();
			}
		}
	}

	private static void ensureWindowsWorker() throws Exception {
		if (winPsProcess != null && winPsProcess.isAlive()) {
			return;
		}
		shutdownWindowsWorker();
		ProcessBuilder pb = new ProcessBuilder(
			"powershell.exe", "-NoLogo", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command", WIN_SMTC_BOOTSTRAP
		);
		pb.redirectErrorStream(false);
		winPsProcess = pb.start();
		winPsIn = new BufferedWriter(new OutputStreamWriter(winPsProcess.getOutputStream(), StandardCharsets.UTF_8));
		winPsOut = new BufferedReader(new InputStreamReader(winPsProcess.getInputStream(), StandardCharsets.UTF_8));
	}

	private static void shutdownWindowsWorker() {
		synchronized (WIN_LOCK) {
			try {
				if (winPsIn != null) winPsIn.close();
			} catch (Exception ignored) {}
			try {
				if (winPsOut != null) winPsOut.close();
			} catch (Exception ignored) {}
			if (winPsProcess != null) {
				winPsProcess.destroyForcibly();
			}
			winPsProcess = null;
			winPsIn = null;
			winPsOut = null;
		}
	}

	// =========================================================================
	// MACOS (AppleScript via osascript: Spotify + Apple Music)
	// =========================================================================

	private static RawTrack pollMacOs(boolean spotifyOnly) {
		String script =
			"set outStr to \"\"\n" +
			"if application \"Spotify\" is running then\n" +
			"  tell application \"Spotify\"\n" +
			"    set st to player state as string\n" +
			"    if st is \"playing\" or st is \"paused\" then\n" +
			"      set tName to name of current track\n" +
			"      set tArtist to artist of current track\n" +
			"      set tAlbum to album of current track\n" +
			"      set tArt to artwork url of current track\n" +
			"      set tDur to duration of current track\n" +
			"      set tPos to (player position * 1000) as integer\n" +
			"      set outStr to \"Spotify\t\" & st & \"\t\" & tName & \"\t\" & tArtist & \"\t\" & tAlbum & \"\t\" & tArt & \"\t\" & tDur & \"\t\" & tPos\n" +
			"    end if\n" +
			"  end tell\n" +
			"end if\n" +
			(spotifyOnly ? "" :
			"if outStr is \"\" and application \"Music\" is running then\n" +
			"  tell application \"Music\"\n" +
			"    set st to player state as string\n" +
			"    if st is \"playing\" or st is \"paused\" then\n" +
			"      set tName to name of current track\n" +
			"      set tArtist to artist of current track\n" +
			"      set tAlbum to album of current track\n" +
			"      set tDur to ((duration of current track) * 1000) as integer\n" +
			"      set tPos to ((player position) * 1000) as integer\n" +
			"      set outStr to \"Music\t\" & st & \"\t\" & tName & \"\t\" & tArtist & \"\t\" & tAlbum & \"\t\t\" & tDur & \"\t\" & tPos\n" +
			"    end if\n" +
			"  end tell\n" +
			"end if\n") +
			"return outStr";

		String res = runCommand(1400, "osascript", "-e", script);
		if (res == null || res.isBlank()) return null;
		String[] p = res.trim().split("\t", -1);
		if (p.length < 8) return null;
		activeMacApp = p[0].trim();
		RawTrack t = new RawTrack();
		t.sourceName = activeMacApp;
		t.playing = "playing".equalsIgnoreCase(p[1].trim());
		t.title = p[2];
		t.artist = p[3];
		t.album = p[4];
		t.artRef = p[5];
		t.durationMs = parseLongSafe(p[6]);
		t.positionMs = parseLongSafe(p[7]);
		return t;
	}

	private static void macMediaMethod(String verb) {
		String app = activeMacApp != null && !activeMacApp.isBlank() ? activeMacApp : "Spotify";
		runCommand(900, "osascript", "-e", "tell application \"" + app + "\" to " + verb);
	}

	private static void macSeek(long absMs) {
		String app = activeMacApp != null && !activeMacApp.isBlank() ? activeMacApp : "Spotify";
		double sec = Math.max(0.0, absMs / 1000.0);
		runCommand(900, "osascript", "-e", String.format(Locale.ROOT, "tell application \"%s\" to set player position to %.2f", app, sec));
	}

	// =========================================================================
	// Artwork loader & dominant vibrant color extractor
	// =========================================================================

	private static BufferedImage loadArtwork(String artRef, String artBase64) {
		BufferedImage decoded = null;
		try {
			if (artBase64 != null && !artBase64.isBlank()) {
				byte[] bytes = Base64.getDecoder().decode(artBase64);
				decoded = ImageIO.read(new ByteArrayInputStream(bytes));
			} else if (artRef != null && !artRef.isBlank()) {
				if (artRef.startsWith("http://") || artRef.startsWith("https://")) {
					HttpRequest req = HttpRequest.newBuilder(URI.create(artRef))
						.timeout(Duration.ofSeconds(4))
						.GET()
						.build();
					HttpResponse<byte[]> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofByteArray());
					if (resp.statusCode() >= 200 && resp.statusCode() < 300 && resp.body() != null) {
						decoded = ImageIO.read(new ByteArrayInputStream(resp.body()));
					}
				} else if (artRef.startsWith("file://")) {
					File f = new File(URI.create(artRef));
					if (f.isFile()) {
						decoded = ImageIO.read(f);
					}
				} else if (artRef.startsWith("data:image/")) {
					int comma = artRef.indexOf(',');
					if (comma > 0) {
						byte[] bytes = Base64.getDecoder().decode(artRef.substring(comma + 1));
						decoded = ImageIO.read(new ByteArrayInputStream(bytes));
					}
				}
			}
		} catch (Exception ignored) {
		}
		if (decoded == null) return null;

		BufferedImage scaled = new BufferedImage(ART_CACHE_SIZE, ART_CACHE_SIZE, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = scaled.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.drawImage(decoded, 0, 0, ART_CACHE_SIZE, ART_CACHE_SIZE, null);
		g.dispose();
		return scaled;
	}

	private static int extractAccentColor(BufferedImage img) {
		int w = img.getWidth();
		int h = img.getHeight();
		long rSum = 0, gSum = 0, bSum = 0, weightSum = 0;
		float[] hsb = new float[3];

		for (int y = 0; y < h; y += 4) {
			for (int x = 0; x < w; x += 4) {
				int rgb = img.getRGB(x, y);
				int r = (rgb >>> 16) & 0xFF;
				int g = (rgb >>> 8) & 0xFF;
				int b = rgb & 0xFF;
				Color.RGBtoHSB(r, g, b, hsb);
				float sat = hsb[1];
				float bri = hsb[2];
				if (bri < 0.22f || bri > 0.96f || sat < 0.22f) {
					continue;
				}
				int weight = Math.max(1, Math.round(sat * 12.0f));
				rSum += (long) r * weight;
				gSum += (long) g * weight;
				bSum += (long) b * weight;
				weightSum += weight;
			}
		}

		if (weightSum == 0L) {
			return 0xE5E5EA;
		}
		int r = (int) Math.min(255, rSum / weightSum);
		int g = (int) Math.min(255, gSum / weightSum);
		int b = (int) Math.min(255, bSum / weightSum);
		Color.RGBtoHSB(r, g, b, hsb);
		hsb[1] = Math.max(hsb[1], 0.55f);
		hsb[2] = Math.max(hsb[2], 0.78f);
		return Color.HSBtoRGB(hsb[0], hsb[1], hsb[2]) & 0x00FFFFFF;
	}

	// =========================================================================
	// Utilities
	// =========================================================================

	private static boolean isSpotifyIdentifier(String s) {
		return s != null && s.toLowerCase(Locale.ROOT).contains("spotify");
	}

	private static String extractQuotedString(String line) {
		int q1 = line.indexOf('"');
		int q2 = line.lastIndexOf('"');
		if (q1 >= 0 && q2 > q1) {
			return line.substring(q1 + 1, q2).replace("\\\"", "\"");
		}
		return "";
	}

	private static long extractLongToken(String line) {
		int sp = line.lastIndexOf(' ');
		if (sp >= 0 && sp + 1 < line.length()) {
			return parseLongSafe(line.substring(sp + 1).trim());
		}
		return 0L;
	}

	private static long parseLongSafe(String s) {
		if (s == null || s.isBlank()) return 0L;
		try {
			return Long.parseLong(s.trim());
		} catch (NumberFormatException e) {
			return 0L;
		}
	}

	private static String runCommand(long timeoutMs, String... cmd) {
		Process p = null;
		try {
			ProcessBuilder pb = new ProcessBuilder(cmd);
			pb.redirectErrorStream(true);
			p = pb.start();
			StringBuilder sb = new StringBuilder();
			try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
				String line;
				while ((line = br.readLine()) != null) {
					sb.append(line).append('\n');
				}
			}
			boolean done = p.waitFor(timeoutMs, TimeUnit.MILLISECONDS);
			if (!done) {
				p.destroyForcibly();
				return null;
			}
			return p.exitValue() == 0 ? sb.toString() : null;
		} catch (Exception e) {
			if (p != null) p.destroyForcibly();
			return null;
		}
	}

	private static final class RawTrack {
		String title;
		String artist;
		String album;
		String artRef;
		String artBase64;
		String trackPath;
		String sourceName;
		boolean playing;
		long durationMs;
		long positionMs;
	}
}
