package dev.buildlord.tabs;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Hangi sekmelerin açık olduğunu tutar.
 * Dosya: .minecraft/config/buildlords_tabs.json  (örnek: {"banners": true, "flags": false})
 * Dosyada olmayan sekmeler varsayılan olarak AÇIK sayılır.
 */
final class TabConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Map<String, Boolean> STATE = new HashMap<>();

	private TabConfig() {
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(BuildLordsTabs.MOD_ID + ".json");
	}

	static void load() {
		STATE.clear();
		Path f = file();
		if (!Files.exists(f)) {
			return;
		}
		try {
			JsonObject o = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
			for (Map.Entry<String, JsonElement> e : o.entrySet()) {
				if (e.getValue().isJsonPrimitive()) {
					STATE.put(e.getKey(), e.getValue().getAsBoolean());
				}
			}
		} catch (IOException | RuntimeException e) {
			BuildLordsTabs.LOG.warn("Ayar dosyası okunamadı, varsayılanlar kullanılacak: {}", e.toString());
		}
	}

	static boolean isEnabled(String id) {
		return STATE.getOrDefault(id, true);
	}

	static void set(String id, boolean enabled) {
		STATE.put(id, enabled);
	}

	static void save() {
		JsonObject o = new JsonObject();
		for (TabInfo t : TabInfo.ALL) {
			o.addProperty(t.id(), isEnabled(t.id()));
		}
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(o), StandardCharsets.UTF_8);
		} catch (IOException e) {
			BuildLordsTabs.LOG.warn("Ayar dosyası yazılamadı: {}", e.toString());
		}
	}
}
