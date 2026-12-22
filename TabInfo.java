package dev.buildlord.tabs;

import java.util.List;

/**
 * Bir sekmenin tanımı.
 *
 * @param id        dahili ad (ayar dosyasında ve veri dosyasında kullanılır)
 * @param title     yaratıcı moddaki sekme başlığı
 * @param shortName ayarlar ekranındaki kısa ad
 * @param iconItem  sekme simgesi olarak kullanılacak eşyanın kimliği
 */
record TabInfo(String id, String title, String shortName, String iconItem) {

	/** Sekmelerin yaratıcı moddaki sırası. */
	static final List<TabInfo> ALL = List.of(
			new TabInfo("tools", "BuildLord'un Araçları", "Araçlar", "minecraft:wooden_axe"),
			new TabInfo("banners", "BuildLord'un Sancak Harfleri", "Sancak Harfleri", "minecraft:white_banner"),
			new TabInfo("blocks", "BuildLord'un Mini Blokları", "Mini Bloklar", "minecraft:grass_block"),
			new TabInfo("letters", "BuildLord'un Harf Kafaları", "Harf Kafaları", "minecraft:name_tag"),
			new TabInfo("humans", "BuildLord'un İnsanları", "İnsanlar", "minecraft:player_head"),
			new TabInfo("monsters", "BuildLord'un Canavarları", "Canavarlar", "minecraft:creeper_head"),
			new TabInfo("food", "BuildLord'un Yiyecekleri", "Yiyecekler", "minecraft:cake"),
			new TabInfo("electronics", "BuildLord'un Elektronik Cihazları", "Elektronik Cihazlar", "minecraft:comparator"),
			new TabInfo("deco", "BuildLord'un Dekoratif Blokları", "Dekoratif Bloklar", "minecraft:barrel"),
			new TabInfo("xmas", "BuildLord'un Yılbaşı Kafaları", "Yılbaşı Kafaları", "minecraft:snowball"),
			new TabInfo("halloween", "BuildLord'un Cadılar Bayramı Kafaları", "Cadılar Bayramı", "minecraft:jack_o_lantern"),
			new TabInfo("flags", "BuildLord'un Ülke Bayrakları", "Ülke Bayrakları", "minecraft:red_banner"),
			new TabInfo("flags2", "BuildLord'un Ülke Bayrakları 2", "Bayraklar 2", "minecraft:blue_banner"),
			new TabInfo("colors", "BuildLord'un Sade Renkleri", "Sade Renkler", "minecraft:red_dye"),
			new TabInfo("charms", "BuildLord'un Tılsımları", "Tılsımlar", "minecraft:enchanting_table"),
			new TabInfo("deco2", "BuildLord'un Dekoratif Blokları 2", "Dekoratif Bloklar 2", "minecraft:bookshelf"),
			new TabInfo("symbols", "BuildLord'un Sembolleri", "Semboller", "minecraft:oak_sign")
	);
}
