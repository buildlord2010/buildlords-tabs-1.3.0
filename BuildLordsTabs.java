package dev.buildlord.tabs;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * BuildLord's Tabs - yaratıcı mod envanterine sekmeler ekleyen istemci modu.
 *
 * Eşyalar, oyunun /give komutuyla kullandığı JSON biçiminden üretilir (ItemStack.CODEC).
 * Hangi sekmelerin açık olduğu config/buildlords_tabs.json dosyasından okunur
 * (ModMenu ayarlar ekranından değiştirilir).
 */
public final class BuildLordsTabs implements ModInitializer {
	public static final String MOD_ID = "buildlords_tabs";
	public static final Logger LOG = LoggerFactory.getLogger("BuildLordsTabs");

	/** Kafa profili için denenecek biçimler (ilk çalışan hatırlanır). */
	private static final int PROFILE_VARIANTS = 3;
	private static volatile int profileVariant = 0;

	@Override
	public void onInitialize() {
		TabConfig.load();
		JsonObject data = readData();
		JsonObject tabData = data.getAsJsonObject("tabs");

		int registered = 0;
		int items = 0;
		for (TabInfo info : TabInfo.ALL) {
			if (!TabConfig.isEnabled(info.id())) {
				continue;
			}
			List<Def> defs;
			if (info.id().equals("banners")) {
				defs = Defs.banners(data);
			} else if (info.id().equals("flags2")) {
				defs = Defs.flagBanners(data);
			} else if (info.id().equals("tools")) {
				defs = ToolDefs.build();
				ToolHandler.init();
			} else {
				defs = Defs.heads(tabData.getAsJsonArray(info.id()));
			}
			registerTab(info, defs);
			registered++;
			items += defs.size();
		}
		// İlk çalıştırmada ayar dosyası oluşsun
		TabConfig.save();

		LOG.info("BuildLord's Tabs yüklendi: {} sekme, {} eşya", registered, items);
	}

	private static JsonObject readData() {
		try (InputStream in = BuildLordsTabs.class.getResourceAsStream("/assets/" + MOD_ID + "/data.json")) {
			if (in == null) {
				throw new IllegalStateException("data.json bulunamadı");
			}
			return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
		} catch (IOException e) {
			throw new IllegalStateException("data.json okunamadı", e);
		}
	}

	private static void registerTab(TabInfo info, List<Def> defs) {
		ResourceKey<CreativeModeTab> key = ResourceKey.create(
				Registries.CREATIVE_MODE_TAB, Identifier.fromNamespaceAndPath(MOD_ID, info.id()));

		Cache cache = new Cache();
		ItemStack[] icon = new ItemStack[1];

		CreativeModeTab tab = FabricCreativeModeTab.builder()
				.title(Component.literal(info.title()))
				.icon(() -> {
					if (icon[0] == null) {
						icon[0] = makeIcon(info.iconItem());
					}
					return icon[0];
				})
				.displayItems((params, output) -> fill(params, output, defs, info.id(), cache))
				.build();

		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, key, tab);
	}

	/** Eşya kimliğinden (ör. "minecraft:cake") simge üretir; olmazsa isim etiketi kullanır. */
	private static ItemStack makeIcon(String itemId) {
		JsonObject o = new JsonObject();
		o.addProperty("id", itemId);
		o.addProperty("count", 1);
		return ItemStack.CODEC.parse(JsonOps.INSTANCE, o)
				.resultOrPartial(msg -> { })
				.orElseGet(() -> new ItemStack(Items.NAME_TAG));
	}

	/** Aynı kayıt defteri için üretilen eşyaları tekrar tekrar üretmemek için önbellek. */
	private static final class Cache {
		WeakReference<Object> holders = new WeakReference<>(null);
		List<ItemStack> stacks = List.of();
	}

	private static void fill(CreativeModeTab.ItemDisplayParameters params, CreativeModeTab.Output output,
							 List<Def> defs, String tabId, Cache cache) {
		Object holders = params.holders();
		if (cache.holders.get() != holders) {
			cache.stacks = build(params, defs, tabId);
			cache.holders = new WeakReference<>(holders);
		}
		for (ItemStack stack : cache.stacks) {
			try {
				output.accept(stack.copy());
			} catch (RuntimeException e) {
				// aynı eşya iki kez eklenmişse atla
			}
		}
	}

	private static List<ItemStack> build(CreativeModeTab.ItemDisplayParameters params, List<Def> defs, String tabId) {
		RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, params.holders());
		List<ItemStack> result = new ArrayList<>(defs.size());
		Set<String> seen = new HashSet<>();
		int failed = 0;
		String firstError = null;

		for (Def def : defs) {
			if (!seen.add(def.key())) {
				continue;
			}

			String[] err = new String[1];
			ItemStack stack = decode(ops, def.json(profileVariant), err);

			// Kafa profili biçimi bu sürümde farklıysa diğer biçimleri dene.
			if (stack == null && def.isHead()) {
				for (int v = 0; v < PROFILE_VARIANTS && stack == null; v++) {
					if (v == profileVariant) {
						continue;
					}
					stack = decode(ops, def.json(v), new String[1]);
					if (stack != null) {
						profileVariant = v;
						LOG.info("Kafa profili biçimi {} ile çalıştı.", v);
					}
				}
			}

			if (stack == null) {
				failed++;
				if (firstError == null) {
					firstError = err[0];
				}
				continue;
			}
			result.add(stack);
		}

		if (failed > 0) {
			LOG.warn("[{}] {} eşya oluşturulamadı. İlk hata: {}", tabId, failed, firstError);
		}
		return result;
	}

	private static ItemStack decode(RegistryOps<JsonElement> ops, JsonObject json, String[] errorOut) {
		return ItemStack.CODEC.parse(ops, json)
				.resultOrPartial(msg -> errorOut[0] = msg)
				.orElse(null);
	}

	// ------------------------------------------------------------------------------------

	/** Bir eşyanın JSON tarifi. */
	abstract static class Def {
		abstract JsonObject json(int profileVariant);

		abstract String key();

		boolean isHead() {
			return false;
		}
	}

	/** Eşya tariflerini veri dosyasından üretir. */
	static final class Defs {
		private Defs() {
		}

		// ---------- Sancak harfleri ----------
		static List<Def> banners(JsonObject data) {
			List<Def> out = new ArrayList<>();
			JsonArray colors = data.getAsJsonArray("colors");
			JsonArray glyphs = data.getAsJsonArray("glyphs");

			for (JsonElement ce : colors) {
				JsonObject color = ce.getAsJsonObject();
				String bg = color.get("id").getAsString();
				String fg = color.get("fg").getAsString();
				String colorName = color.get("tr").getAsString();

				for (JsonElement ge : glyphs) {
					JsonObject glyph = ge.getAsJsonObject();
					String ch = glyph.get("c").getAsString();

					JsonArray patterns = new JsonArray();
					for (JsonElement le : glyph.getAsJsonArray("l")) {
						JsonArray layer = le.getAsJsonArray();
						JsonObject p = new JsonObject();
						p.addProperty("pattern", "minecraft:" + layer.get(0).getAsString());
						p.addProperty("color", layer.get(1).getAsString().equals("fg") ? fg : bg);
						patterns.add(p);
					}

					JsonObject components = new JsonObject();
					components.addProperty("minecraft:item_name", colorName + " Sancak: " + ch);
					components.add("minecraft:banner_patterns", patterns);

					JsonObject stack = new JsonObject();
					stack.addProperty("id", "minecraft:" + bg + "_banner");
					stack.addProperty("count", 1);
					stack.add("components", components);

					out.add(new FixedDef(stack, bg + ":" + ch));
				}
			}
			return out;
		}

		// ---------- Bayraklar 2: sancak deseniyle ülke bayrakları ----------
		static List<Def> flagBanners(JsonObject data) {
			List<Def> out = new ArrayList<>();
			JsonArray flags = data.getAsJsonArray("flags2");
			if (flags == null) {
				return out;
			}
			for (JsonElement fe : flags) {
				JsonObject flag = fe.getAsJsonObject();
				String name = flag.get("n").getAsString();
				String base = flag.get("b").getAsString();

				JsonArray patterns = new JsonArray();
				for (JsonElement le : flag.getAsJsonArray("l")) {
					JsonArray layer = le.getAsJsonArray();
					JsonObject p = new JsonObject();
					p.addProperty("pattern", "minecraft:" + layer.get(0).getAsString());
					p.addProperty("color", layer.get(1).getAsString());
					patterns.add(p);
				}

				JsonObject components = new JsonObject();
				components.addProperty("minecraft:item_name", name + " Bayrağı");
				components.add("minecraft:banner_patterns", patterns);

				JsonObject stack = new JsonObject();
				stack.addProperty("id", "minecraft:" + base + "_banner");
				stack.addProperty("count", 1);
				stack.add("components", components);
				out.add(new FixedDef(stack, "flag:" + name));
			}
			return out;
		}

		// ---------- Tüm kafa sekmeleri ----------
		static List<Def> heads(JsonArray array) {
			List<Def> out = new ArrayList<>();
			if (array == null) {
				return out;
			}
			for (JsonElement e : array) {
				JsonObject o = e.getAsJsonObject();
				out.add(new HeadDef(
						o.get("n").getAsString(),
						o.get("h").getAsString(),
						o.has("k") ? o.get("k").getAsString() : null,
						o.has("s") ? o.get("s").getAsString() : null));
			}
			return out;
		}
	}

	/** Hazır JSON'u olan eşya (sancaklar). */
	static final class FixedDef extends Def {
		private final JsonObject json;
		private final String key;

		FixedDef(JsonObject json, String key) {
			this.json = json;
			this.key = key;
		}

		@Override
		JsonObject json(int profileVariant) {
			return json;
		}

		@Override
		String key() {
			return key;
		}
	}

	/** Dokusu textures.minecraft.net üzerindeki bir oyuncu kafası. */
	static final class HeadDef extends Def {
		private static final String PROFILE_NAME = "BLTabs";
		private final String name;
		private final String hash;
		/** Oyunun çeviri anahtarı (ör. block.minecraft.oak_planks). Varsa oyun dilinde görünür. */
		private final String translateKey;
		/** Çeviriden sonra eklenecek ek yazı (ör. " (green)"). */
		private final String suffix;

		HeadDef(String name, String hash, String translateKey, String suffix) {
			this.name = name;
			this.hash = hash;
			this.translateKey = translateKey;
			this.suffix = suffix;
		}

		@Override
		boolean isHead() {
			return true;
		}

		@Override
		String key() {
			return name + "#" + hash;
		}

		@Override
		JsonObject json(int variant) {
			String textureJson = "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/" + hash + "\"}}}";
			String value = Base64.getEncoder().encodeToString(textureJson.getBytes(StandardCharsets.UTF_8));

			JsonObject prop = new JsonObject();
			prop.addProperty("name", "textures");
			prop.addProperty("value", value);
			JsonArray props = new JsonArray();
			props.add(prop);

			JsonObject profile = new JsonObject();
			if (variant == 0 || variant == 2) {
				profile.addProperty("name", PROFILE_NAME);
			}
			if (variant == 2) {
				UUID uuid = UUID.nameUUIDFromBytes(hash.getBytes(StandardCharsets.UTF_8));
				long msb = uuid.getMostSignificantBits();
				long lsb = uuid.getLeastSignificantBits();
				JsonArray id = new JsonArray();
				id.add((int) (msb >> 32));
				id.add((int) msb);
				id.add((int) (lsb >> 32));
				id.add((int) lsb);
				profile.add("id", id);
			}
			profile.add("properties", props);

			// Eşya adı: kafanın kendi adı (profil adı "BLTabs" görünmesin diye custom_name kullanılır).
			JsonObject display = new JsonObject();
			if (translateKey != null) {
				String base = name;
				if (suffix != null && name.endsWith(suffix.trim())) {
					base = name.substring(0, name.length() - suffix.trim().length()).trim();
				}
				display.addProperty("translate", translateKey);
				display.addProperty("fallback", base);
				if (suffix != null) {
					JsonArray extra = new JsonArray();
					extra.add(suffix);
					display.add("extra", extra);
				}
			} else {
				display.addProperty("text", name);
			}
			display.addProperty("italic", false);

			JsonObject components = new JsonObject();
			components.add("minecraft:custom_name", display);
			components.add("minecraft:profile", profile);

			JsonObject stack = new JsonObject();
			stack.addProperty("id", "minecraft:player_head");
			stack.addProperty("count", 1);
			stack.add("components", components);
			return stack;
		}
	}
}
