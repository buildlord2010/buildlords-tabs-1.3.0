package dev.buildlord.tabs;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Editör Baltası paneli: işlemi ve hangi blokla yapılacağını buradan seçersin.
 * Blok listesi, envanterindeki (ve yan elindeki) bloklardır; yaratıcı modda istediğin bloğu
 * envanterine alıp buradan seçebilirsin.
 */
final class EditorScreen extends Screen {
	private static final String[] DIRS = {"Baktığın yön", "Yukarı", "Aşağı"};
	private static final int PER_PAGE = 6;
	private static int page = 0;

	private Button header;
	private Button targetButton;
	private Button sourceButton;
	private Button countLabel;
	private Button dirButton;
	private Button pageLabel;
	private final List<Button> paletteButtons = new ArrayList<>();
	private final List<String[]> palette = new ArrayList<>(); // {id, ad}

	EditorScreen() {
		super(Component.literal("Editör Baltası"));
	}

	@Override
	public boolean isPauseScreen() {
		return false; // komutların gönderilebilmesi için oyun durmasın
	}

	private void buildPalette() {
		palette.clear();
		Map<String, String> found = new LinkedHashMap<>();
		found.put("minecraft:air", "Hava (boşalt)");
		Player p = Minecraft.getInstance().player;
		if (p != null) {
			List<ItemStack> stacks = new ArrayList<>();
			stacks.add(p.getOffhandItem());
			int size = Math.min(p.getInventory().getContainerSize(), 36);
			for (int i = 0; i < size; i++) {
				stacks.add(p.getInventory().getItem(i));
			}
			for (ItemStack s : stacks) {
				if (s != null && !s.isEmpty() && s.getItem() instanceof BlockItem bi) {
					String id = BuiltInRegistries.BLOCK.getKey(bi.getBlock()).toString();
					found.putIfAbsent(id, s.getHoverName().getString());
				}
			}
		}
		for (Map.Entry<String, String> e : found.entrySet()) {
			palette.add(new String[]{e.getKey(), e.getValue()});
		}
	}

	private static String shortId(String id) {
		return id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
	}

	private Button add(int x, int y, int w, String label, Runnable action) {
		Button b = Button.builder(Component.literal(label), btn -> {
			action.run();
			refresh();
		}).bounds(x, y, w, 20).build();
		this.addRenderableWidget(b);
		return b;
	}

	@Override
	protected void init() {
		buildPalette();
		paletteButtons.clear();

		int left = this.width / 2 - 155;
		int right = this.width / 2 + 10;

		header = Button.builder(Component.literal(EditorOps.status), b -> { })
				.bounds(left, 6, 310, 20).build();
		header.active = false;
		this.addRenderableWidget(header);

		// --- sol: işlemler (2 sütun)
		int c1 = left;
		int c2 = left + 82;
		int w = 78;
		int y = 30;
		int step = 21;
		add(c1, y, w, "Doldur", EditorOps::set);
		add(c2, y, w, "Değiştir", EditorOps::replace);
		y += step;
		add(c1, y, w, "Temizle", EditorOps::clear);
		add(c2, y, w, "Duvarlar", EditorOps::walls);
		y += step;
		add(c1, y, w, "Boş Kutu", EditorOps::hollow);
		add(c2, y, w, "Dış Yüzey", EditorOps::outline);
		y += step;
		add(c1, y, w, "Küre", () -> EditorOps.sphere(false));
		add(c2, y, w, "Boş Küre", () -> EditorOps.sphere(true));
		y += step;
		add(c1, y, w, "Silindir", () -> EditorOps.cylinder(false));
		add(c2, y, w, "Boş Silindir", () -> EditorOps.cylinder(true));
		y += step;
		add(c1, y, w, "Kopyala", EditorOps::copy);
		add(c2, y, w, "Yapıştır", EditorOps::paste);
		y += step;
		add(c1, y, w, "Taşı", EditorOps::move);
		add(c2, y, w, "Yığınla", EditorOps::stack);
		y += step;
		add(c1, y, w, "Geri Al", EditorOps::undo);
		add(c2, y, w, "Yinele", EditorOps::redo);
		y += step + 4;

		add(c1, y, 28, "-", () -> EditorOps.count = Math.max(1, EditorOps.count - 1));
		countLabel = Button.builder(Component.literal(""), b -> { }).bounds(c1 + 30, y, 100, 20).build();
		countLabel.active = false;
		this.addRenderableWidget(countLabel);
		add(c1 + 132, y, 28, "+", () -> EditorOps.count = Math.min(50, EditorOps.count + 1));
		y += step;
		dirButton = add(c1, y, 160, "", () -> EditorOps.dirMode = (EditorOps.dirMode + 1) % DIRS.length);
		y += step;
		add(c1, y, 160, "Kapat", this::onClose);

		// --- sağ: blok seçimi
		int ry = 30;
		targetButton = add(right, ry, 145, "", () -> EditorOps.selectingSource = false);
		ry += step;
		sourceButton = add(right, ry, 145, "", () -> EditorOps.selectingSource = true);
		ry += step + 2;
		for (int i = 0; i < PER_PAGE; i++) {
			final int slot = i;
			Button pb = add(right, ry, 145, "", () -> choose(slot));
			paletteButtons.add(pb);
			ry += step;
		}
		add(right, ry, 30, "<", () -> page = Math.max(0, page - 1));
		pageLabel = Button.builder(Component.literal(""), b -> { }).bounds(right + 32, ry, 81, 20).build();
		pageLabel.active = false;
		this.addRenderableWidget(pageLabel);
		add(right + 115, ry, 30, ">", () -> page = Math.min(maxPage(), page + 1));

		refresh();
	}

	private int maxPage() {
		return Math.max(0, (palette.size() - 1) / PER_PAGE);
	}

	private void choose(int slot) {
		int idx = page * PER_PAGE + slot;
		if (idx < 0 || idx >= palette.size()) {
			return;
		}
		String id = palette.get(idx)[0];
		if (EditorOps.selectingSource) {
			EditorOps.source = id;
		} else {
			EditorOps.target = id;
		}
	}

	private void refresh() {
		if (header == null) {
			return;
		}
		page = Math.min(page, maxPage());
		header.setMessage(Component.literal(EditorOps.status));
		targetButton.setMessage(Component.literal((EditorOps.selectingSource ? "  " : "> ") + "Hedef: " + shortId(EditorOps.target)));
		sourceButton.setMessage(Component.literal((EditorOps.selectingSource ? "> " : "  ") + "Kaynak: " + shortId(EditorOps.source)));
		countLabel.setMessage(Component.literal("Sayı / yarıçap: " + EditorOps.count));
		dirButton.setMessage(Component.literal("Yön: " + DIRS[EditorOps.dirMode]));
		pageLabel.setMessage(Component.literal("Sayfa " + (page + 1) + "/" + (maxPage() + 1)));
		for (int i = 0; i < paletteButtons.size(); i++) {
			int idx = page * PER_PAGE + i;
			Button b = paletteButtons.get(i);
			if (idx < palette.size()) {
				b.visible = true;
				b.setMessage(Component.literal(palette.get(idx)[1]));
			} else {
				b.visible = false;
			}
		}
	}

	@Override
	public void onClose() {
		Minecraft.getInstance().gui.setScreen(null);
	}
}
