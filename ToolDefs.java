package dev.buildlord.tabs;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/**
 * "BuildLord'un Araçları" sekmesindeki eşyalar.
 * Her aracın içinde minecraft:custom_data = {"buildlords_tool": "<kimlik>"} bulunur.
 * Sadece bu etiketi taşıyan eşyalar (yaratıcı envanterden alınanlar) araç olarak çalışır;
 * sıradan boya/çubuk/tüy hiçbir şey yapmaz.
 */
final class ToolDefs {
	private ToolDefs() {
	}

	/** Renk kimliği, Türkçe ad, RGB (boya rengi). */
	static final Object[][] COLORS = {
			{"white", "Beyaz", 0xF9FFFE}, {"light_gray", "Açık Gri", 0x9D9D97}, {"gray", "Gri", 0x474F52},
			{"black", "Siyah", 0x1D1D21}, {"brown", "Kahverengi", 0x835432}, {"red", "Kırmızı", 0xB02E26},
			{"orange", "Turuncu", 0xF9801D}, {"yellow", "Sarı", 0xFED83D}, {"lime", "Açık Yeşil", 0x80C71F},
			{"green", "Yeşil", 0x5E7C16}, {"cyan", "Camgöbeği", 0x169C9C}, {"light_blue", "Açık Mavi", 0x3AB3DA},
			{"blue", "Mavi", 0x3C44AA}, {"purple", "Mor", 0x8932B8}, {"magenta", "Eflatun", 0xC74EBD},
			{"pink", "Pembe", 0xF38BAA}
	};

	static List<BuildLordsTabs.Def> build() {
		List<BuildLordsTabs.Def> out = new ArrayList<>();

		for (Object[] c : COLORS) {
			String id = (String) c[0];
			String tr = (String) c[1];
			int rgb = (Integer) c[2];
			out.add(tool("minecraft:" + id + "_dye", "marker:" + id, tr + " İşaretleyici", String.format("#%06X", rgb),
					"Sağ tık: köşe seç (2 köşe = alan)", "Shift + sağ tık: işareti kaldır"));
		}

		out.add(tool("minecraft:feather", "undo", "Son Blok Aracı", "#FFFFFF",
				"Sağ tık: en son koyduğun bloğu göster", "Koordinatını ve (varsa) içindekileri yazar"));
		out.add(tool("minecraft:blaze_rod", "fill_h", "Yatay Doldurma Çubuğu", "#FFAA00",
				"Bir yüzeye sağ tık: işaretli alanı yatay düzlemde doldurur",
				"Doldurulacak blok YAN ELİNDE olmalı", "Komut kullanır: yetki (OP / hile) gerekir"));
		out.add(tool("minecraft:stick", "fill_v", "Dikey Doldurma Çubuğu", "#55FFFF",
				"Bir yüzeye sağ tık: işaretli alanı dikey düzlemde doldurur",
				"Doldurulacak blok YAN ELİNDE olmalı", "Komut kullanır: yetki (OP / hile) gerekir"));
		out.add(tool("minecraft:wooden_axe", "wand", "Editör Baltası", "#FFAA00",
				"Sol tık (blok): 1. köşe  |  Sağ tık (blok): 2. köşe",
				"Havaya sağ tık veya shift + sağ tık: Editör Paneli",
				"Panelden işlemi ve blokları seçersin (WorldEdit gibi)",
				"Komut kullanır: yetki (OP / hile) gerekir"));
		out.add(tool("minecraft:amethyst_shard", "tex", "Doku Aracı", "#C77DFF",
				"Blok koyar gibi sağ tıkla",
				"Hotbar'daki DİĞER bloklardan rastgele birini koyar",
				"Komut kullanır: yetki (OP / hile) gerekir"));
		out.add(tool("minecraft:prismarine_shard", "texw", "Oranlı Doku Aracı", "#4DD0E1",
				"Blok koyar gibi sağ tıkla",
				"Hotbar'daki diğer bloklardan rastgele koyar; 1. slota yakın bloklar daha sık gelir",
				"Komut kullanır: yetki (OP / hile) gerekir"));
		return out;
	}

	private static BuildLordsTabs.Def tool(String itemId, String toolId, String name, String color, String... lore) {
		JsonObject display = new JsonObject();
		display.addProperty("text", name);
		display.addProperty("italic", false);
		display.addProperty("color", color);

		JsonArray loreArray = new JsonArray();
		for (String line : lore) {
			JsonObject l = new JsonObject();
			l.addProperty("text", line);
			l.addProperty("italic", false);
			l.addProperty("color", "gray");
			loreArray.add(l);
		}

		JsonObject data = new JsonObject();
		data.addProperty(ToolHandler.TOOL_KEY, toolId);

		JsonObject components = new JsonObject();
		components.add("minecraft:custom_name", display);
		components.add("minecraft:lore", loreArray);
		components.add("minecraft:custom_data", data);
		components.addProperty("minecraft:enchantment_glint_override", true);

		JsonObject stack = new JsonObject();
		stack.addProperty("id", itemId);
		stack.addProperty("count", 1);
		stack.add("components", components);
		return new BuildLordsTabs.FixedDef(stack, "tool:" + toolId);
	}
}
