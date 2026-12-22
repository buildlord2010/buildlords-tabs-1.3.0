package dev.buildlord.tabs;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Editör Baltası işlemleri (WorldEdit benzeri). Hepsi istemci tarafında hesaplanır ve
 * vanilla komutlarıyla (/fill, /clone) uygulanır, bu yüzden yetki (OP / hile) gerekir.
 * Komutlar sunucuyu yormamak için her tick'te belli sayıda gönderilir.
 */
final class EditorOps {
	private EditorOps() {
	}

	// ---- panelin hatırladığı ayarlar
	static String target = "minecraft:stone";
	static String source = "minecraft:air";
	static boolean selectingSource = false;
	static int count = 5;
	static int dirMode = 0; // 0: baktığın yön, 1: yukarı, 2: aşağı
	static String status = "Köşe seç: sol tık = 1. köşe, sağ tık = 2. köşe";

	private static final int COMMANDS_PER_TICK = 16;
	private static final int MAX_FILL = 32768;
	private static final int MAX_SNAPSHOT = 500_000;
	private static final int MAX_UNDO = 20;

	private static final ArrayDeque<String> QUEUE = new ArrayDeque<>();
	private static final ArrayDeque<Snap> UNDO = new ArrayDeque<>();
	private static final ArrayDeque<Snap> REDO = new ArrayDeque<>();
	private static Clip clip;

	record Box(int x1, int y1, int z1, int x2, int y2, int z2) {
		long volume() {
			return (long) (x2 - x1 + 1) * (y2 - y1 + 1) * (z2 - z1 + 1);
		}
		Box union(Box o) {
			return new Box(Math.min(x1, o.x1), Math.min(y1, o.y1), Math.min(z1, o.z1),
					Math.max(x2, o.x2), Math.max(y2, o.y2), Math.max(z2, o.z2));
		}
	}

	private record Run(int x1, int x2, int y, int z, String state) {
	}

	private record Snap(Box box, List<Run> runs) {
	}

	private record Clip(Box box, int offX, int offY, int offZ) {
	}

	static void reset() {
		QUEUE.clear();
		UNDO.clear();
		REDO.clear();
		clip = null;
	}

	static void tick(Minecraft mc) {
		if (mc.player == null) {
			return;
		}
		for (int i = 0; i < COMMANDS_PER_TICK && !QUEUE.isEmpty(); i++) {
			mc.player.connection.sendCommand(QUEUE.poll());
		}
	}

	// ------------------------------------------------------------------ yardımcılar

	private static Player player() {
		return Minecraft.getInstance().player;
	}

	/** Baltayla seçilen alan (yoksa null). */
	static Box region() {
		BlockPos[] p = ToolHandler.wandPositions();
		if (p == null) {
			return null;
		}
		return new Box(Math.min(p[0].getX(), p[1].getX()), Math.min(p[0].getY(), p[1].getY()), Math.min(p[0].getZ(), p[1].getZ()),
				Math.max(p[0].getX(), p[1].getX()), Math.max(p[0].getY(), p[1].getY()), Math.max(p[0].getZ(), p[1].getZ()));
	}

	private static Box needRegion() {
		Box r = region();
		if (r == null) {
			status = "Önce Editör Baltası ile iki köşe seç (sol tık / sağ tık).";
		}
		return r;
	}

	private static Direction facing() {
		Player p = player();
		return p == null ? Direction.NORTH : p.getDirection();
	}

	private static int[] dirVector() {
		if (dirMode == 1) {
			return new int[]{0, 1, 0};
		}
		if (dirMode == 2) {
			return new int[]{0, -1, 0};
		}
		Direction d = facing();
		return new int[]{d.getStepX(), 0, d.getStepZ()};
	}

	private static String stateString(BlockState state) {
		String s = state.toString();
		int a = s.indexOf('{');
		int b = s.indexOf('}');
		if (a >= 0 && b > a) {
			return s.substring(a + 1, b) + s.substring(b + 1);
		}
		return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
	}

	private static void fillCmd(Box b, String block) {
		long vol = b.volume();
		if (vol > MAX_FILL) {
			long dx = b.x2() - b.x1() + 1L;
			long dy = b.y2() - b.y1() + 1L;
			long dz = b.z2() - b.z1() + 1L;
			if (dx >= dy && dx >= dz) {
				int mid = b.x1() + (int) (dx / 2) - 1;
				fillCmd(new Box(b.x1(), b.y1(), b.z1(), mid, b.y2(), b.z2()), block);
				fillCmd(new Box(mid + 1, b.y1(), b.z1(), b.x2(), b.y2(), b.z2()), block);
			} else if (dy >= dz) {
				int mid = b.y1() + (int) (dy / 2) - 1;
				fillCmd(new Box(b.x1(), b.y1(), b.z1(), b.x2(), mid, b.z2()), block);
				fillCmd(new Box(b.x1(), mid + 1, b.z1(), b.x2(), b.y2(), b.z2()), block);
			} else {
				int mid = b.z1() + (int) (dz / 2) - 1;
				fillCmd(new Box(b.x1(), b.y1(), b.z1(), b.x2(), b.y2(), mid), block);
				fillCmd(new Box(b.x1(), b.y1(), mid + 1, b.x2(), b.y2(), b.z2()), block);
			}
			return;
		}
		QUEUE.add("fill " + b.x1() + " " + b.y1() + " " + b.z1() + " " + b.x2() + " " + b.y2() + " " + b.z2() + " " + block);
	}

	private static void fillCmd(Box b, String block, String extra) {
		QUEUE.add("fill " + b.x1() + " " + b.y1() + " " + b.z1() + " " + b.x2() + " " + b.y2() + " " + b.z2() + " " + block + " " + extra);
	}

	/** Kutunun 6 yüzünü (dış kabuk) doldurur. */
	private static void faces(Box b, String block, boolean includeTopBottom) {
		fillCmd(new Box(b.x1(), b.y1(), b.z1(), b.x1(), b.y2(), b.z2()), block);
		if (b.x2() != b.x1()) {
			fillCmd(new Box(b.x2(), b.y1(), b.z1(), b.x2(), b.y2(), b.z2()), block);
		}
		if (b.z2() - b.z1() >= 1) {
			fillCmd(new Box(b.x1() + 1, b.y1(), b.z1(), b.x2() - 1, b.y2(), b.z1()), block);
			fillCmd(new Box(b.x1() + 1, b.y1(), b.z2(), b.x2() - 1, b.y2(), b.z2()), block);
		}
		if (includeTopBottom) {
			if (b.x2() - b.x1() >= 2 && b.z2() - b.z1() >= 2) {
				fillCmd(new Box(b.x1() + 1, b.y1(), b.z1() + 1, b.x2() - 1, b.y1(), b.z2() - 1), block);
				if (b.y2() != b.y1()) {
					fillCmd(new Box(b.x1() + 1, b.y2(), b.z1() + 1, b.x2() - 1, b.y2(), b.z2() - 1), block);
				}
			}
		}
	}

	// ------------------------------------------------------------------ geri al kaydı

	private static boolean columnLoaded(Level level, int x, int z) {
		return level.getChunkSource().getChunkNow(x >> 4, z >> 4) != null;
	}

	private static Snap capture(Box b) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || b.volume() > MAX_SNAPSHOT) {
			return null;
		}
		for (int x = b.x1(); x <= b.x2() + 16; x += 16) {
			for (int z = b.z1(); z <= b.z2() + 16; z += 16) {
				if (!columnLoaded(mc.level, Math.min(x, b.x2()), Math.min(z, b.z2()))) {
					return null;
				}
			}
		}
		List<Run> runs = new ArrayList<>();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int y = b.y1(); y <= b.y2(); y++) {
			for (int z = b.z1(); z <= b.z2(); z++) {
				int runStart = b.x1();
				BlockState runState = mc.level.getBlockState(pos.set(runStart, y, z));
				for (int x = b.x1() + 1; x <= b.x2() + 1; x++) {
					BlockState st = x <= b.x2() ? mc.level.getBlockState(pos.set(x, y, z)) : null;
					if (st == null || !st.equals(runState)) {
						runs.add(new Run(runStart, x - 1, y, z, stateString(runState)));
						runStart = x;
						runState = st;
					}
				}
			}
		}
		return new Snap(b, runs);
	}

	/** İşlemden önce çağrılır: alanın mevcut halini geri alma listesine ekler. */
	private static void remember(Box b) {
		Snap s = capture(b);
		if (s == null) {
			UNDO.clear();
			status = "Uyarı: alan çok büyük veya yüklü değil, bu işlem geri alınamaz.";
			return;
		}
		UNDO.push(s);
		while (UNDO.size() > MAX_UNDO) {
			UNDO.removeLast();
		}
		REDO.clear();
	}

	private static void restore(Snap s) {
		for (Run r : s.runs()) {
			QUEUE.add("fill " + r.x1() + " " + r.y() + " " + r.z() + " " + r.x2() + " " + r.y() + " " + r.z() + " " + r.state());
		}
	}

	static void undo() {
		Snap s = UNDO.poll();
		if (s == null) {
			status = "Geri alınacak işlem yok.";
			return;
		}
		Snap now = capture(s.box());
		if (now != null) {
			REDO.push(now);
		}
		restore(s);
		status = "Geri alındı.";
	}

	static void redo() {
		Snap s = REDO.poll();
		if (s == null) {
			status = "Yinelenecek işlem yok.";
			return;
		}
		Snap now = capture(s.box());
		if (now != null) {
			UNDO.push(now);
		}
		restore(s);
		status = "Yinelendi.";
	}

	// ------------------------------------------------------------------ alan işlemleri

	static void set() {
		Box r = needRegion();
		if (r == null) {
			return;
		}
		remember(r);
		fillCmd(r, target);
		status = "Dolduruluyor: " + r.volume() + " blok (" + target + ")";
	}

	static void replace() {
		Box r = needRegion();
		if (r == null) {
			return;
		}
		remember(r);
		splitReplace(r);
		status = "Değiştiriliyor: " + source + " -> " + target;
	}

	private static void splitReplace(Box b) {
		long vol = b.volume();
		if (vol > MAX_FILL) {
			long dx = b.x2() - b.x1() + 1L;
			long dy = b.y2() - b.y1() + 1L;
			long dz = b.z2() - b.z1() + 1L;
			if (dx >= dy && dx >= dz) {
				int mid = b.x1() + (int) (dx / 2) - 1;
				splitReplace(new Box(b.x1(), b.y1(), b.z1(), mid, b.y2(), b.z2()));
				splitReplace(new Box(mid + 1, b.y1(), b.z1(), b.x2(), b.y2(), b.z2()));
			} else if (dy >= dz) {
				int mid = b.y1() + (int) (dy / 2) - 1;
				splitReplace(new Box(b.x1(), b.y1(), b.z1(), b.x2(), mid, b.z2()));
				splitReplace(new Box(b.x1(), mid + 1, b.z1(), b.x2(), b.y2(), b.z2()));
			} else {
				int mid = b.z1() + (int) (dz / 2) - 1;
				splitReplace(new Box(b.x1(), b.y1(), b.z1(), b.x2(), b.y2(), mid));
				splitReplace(new Box(b.x1(), b.y1(), mid + 1, b.x2(), b.y2(), b.z2()));
			}
			return;
		}
		fillCmd(b, target, "replace " + source);
	}

	static void clear() {
		Box r = needRegion();
		if (r == null) {
			return;
		}
		remember(r);
		fillCmd(r, "minecraft:air");
		status = "Alan temizleniyor: " + r.volume() + " blok";
	}

	static void walls() {
		Box r = needRegion();
		if (r == null) {
			return;
		}
		remember(r);
		faces(r, target, false);
		status = "Duvarlar yapılıyor (" + target + ")";
	}

	static void hollow() {
		Box r = needRegion();
		if (r == null) {
			return;
		}
		remember(r);
		if (r.x2() - r.x1() >= 2 && r.y2() - r.y1() >= 2 && r.z2() - r.z1() >= 2) {
			fillCmd(new Box(r.x1() + 1, r.y1() + 1, r.z1() + 1, r.x2() - 1, r.y2() - 1, r.z2() - 1), "minecraft:air");
		}
		faces(r, target, true);
		status = "İçi boş kutu yapılıyor (" + target + ")";
	}

	static void outline() {
		Box r = needRegion();
		if (r == null) {
			return;
		}
		remember(r);
		faces(r, target, true);
		status = "Dış yüzey kaplanıyor (" + target + ")";
	}

	// ------------------------------------------------------------------ küre / silindir

	private static BlockPos centre() {
		Player p = player();
		return p == null ? BlockPos.ZERO : p.blockPosition();
	}

	static void sphere(boolean hollow) {
		int r = Math.min(Math.max(count, 1), 20);
		BlockPos c = centre();
		remember(new Box(c.getX() - r, c.getY() - r, c.getZ() - r, c.getX() + r, c.getY() + r, c.getZ() + r));
		double outer = (r + 0.5) * (r + 0.5);
		double inner = (r - 0.5) * (r - 0.5);
		for (int dy = -r; dy <= r; dy++) {
			for (int dz = -r; dz <= r; dz++) {
				double rest = outer - dy * dy - dz * dz;
				if (rest < 0) {
					continue;
				}
				int hx = (int) Math.floor(Math.sqrt(rest));
				double restIn = inner - dy * dy - dz * dz;
				row(c, dy, dz, hx, hollow && restIn >= 0 ? (int) Math.floor(Math.sqrt(restIn)) : -1, hollow);
			}
		}
		status = (hollow ? "İçi boş küre" : "Küre") + " yapılıyor, yarıçap " + r;
	}

	static void cylinder(boolean hollow) {
		int r = Math.min(Math.max(count, 1), 20);
		int h = Math.min(Math.max(count, 1), 64);
		BlockPos c = centre();
		remember(new Box(c.getX() - r, c.getY(), c.getZ() - r, c.getX() + r, c.getY() + h - 1, c.getZ() + r));
		double outer = (r + 0.5) * (r + 0.5);
		double inner = (r - 0.5) * (r - 0.5);
		for (int dy = 0; dy < h; dy++) {
			for (int dz = -r; dz <= r; dz++) {
				double rest = outer - dz * dz;
				if (rest < 0) {
					continue;
				}
				int hx = (int) Math.floor(Math.sqrt(rest));
				double restIn = inner - dz * dz;
				row(c, dy, dz, hx, hollow && restIn >= 0 ? (int) Math.floor(Math.sqrt(restIn)) : -1, hollow);
			}
		}
		status = (hollow ? "İçi boş silindir" : "Silindir") + " yapılıyor, yarıçap/yükseklik " + r + "/" + h;
	}

	/** Bir satırı (x ekseninde) doldurur; hollow ve iç yarıçap varsa iki uç parçayı. */
	private static void row(BlockPos c, int dy, int dz, int hx, int innerHx, boolean hollow) {
		int y = c.getY() + dy;
		int z = c.getZ() + dz;
		if (hollow && innerHx >= 0) {
			QUEUE.add("fill " + (c.getX() - hx) + " " + y + " " + z + " " + (c.getX() - innerHx - 1) + " " + y + " " + z + " " + target);
			QUEUE.add("fill " + (c.getX() + innerHx + 1) + " " + y + " " + z + " " + (c.getX() + hx) + " " + y + " " + z + " " + target);
		} else {
			QUEUE.add("fill " + (c.getX() - hx) + " " + y + " " + z + " " + (c.getX() + hx) + " " + y + " " + z + " " + target);
		}
	}

	// ------------------------------------------------------------------ kopyala / yapıştır / taşı / yığınla

	private static boolean tooBigForClone(Box r) {
		if (r.volume() > MAX_FILL) {
			status = "Alan çok büyük (en fazla " + MAX_FILL + " blok): bu işlem için alanı küçült.";
			return true;
		}
		return false;
	}

	static void copy() {
		Box r = needRegion();
		if (r == null || tooBigForClone(r)) {
			return;
		}
		BlockPos p = centre();
		clip = new Clip(r, r.x1() - p.getX(), r.y1() - p.getY(), r.z1() - p.getZ());
		status = "Kopyalandı: " + r.volume() + " blok";
	}

	static void paste() {
		if (clip == null) {
			status = "Önce bir alanı kopyala.";
			return;
		}
		BlockPos p = centre();
		Box s = clip.box();
		int dx = p.getX() + clip.offX();
		int dy = p.getY() + clip.offY();
		int dz = p.getZ() + clip.offZ();
		Box dest = new Box(dx, dy, dz, dx + (s.x2() - s.x1()), dy + (s.y2() - s.y1()), dz + (s.z2() - s.z1()));
		remember(dest);
		cloneCmd(s, dx, dy, dz);
		status = "Yapıştırılıyor (bulunduğun konuma göre)";
	}

	private static void cloneCmd(Box s, int dx, int dy, int dz) {
		QUEUE.add("clone " + s.x1() + " " + s.y1() + " " + s.z1() + " " + s.x2() + " " + s.y2() + " " + s.z2()
				+ " " + dx + " " + dy + " " + dz + " replace force");
	}

	static void move() {
		Box r = needRegion();
		if (r == null || tooBigForClone(r)) {
			return;
		}
		int[] d = dirVector();
		int n = Math.max(count, 1);
		Box dest = new Box(r.x1() + d[0] * n, r.y1() + d[1] * n, r.z1() + d[2] * n, r.x2() + d[0] * n, r.y2() + d[1] * n, r.z2() + d[2] * n);
		remember(r.union(dest));
		cloneCmd(r, dest.x1(), dest.y1(), dest.z1());

		// Eski yerde, yeni alanla çakışmayan şeridi temizle
		Box strip = r;
		if (d[0] != 0) {
			int t = Math.min(n, r.x2() - r.x1() + 1);
			strip = d[0] > 0 ? new Box(r.x1(), r.y1(), r.z1(), r.x1() + t - 1, r.y2(), r.z2())
					: new Box(r.x2() - t + 1, r.y1(), r.z1(), r.x2(), r.y2(), r.z2());
		} else if (d[1] != 0) {
			int t = Math.min(n, r.y2() - r.y1() + 1);
			strip = d[1] > 0 ? new Box(r.x1(), r.y1(), r.z1(), r.x2(), r.y1() + t - 1, r.z2())
					: new Box(r.x1(), r.y2() - t + 1, r.z1(), r.x2(), r.y2(), r.z2());
		} else {
			int t = Math.min(n, r.z2() - r.z1() + 1);
			strip = d[2] > 0 ? new Box(r.x1(), r.y1(), r.z1(), r.x2(), r.y2(), r.z1() + t - 1)
					: new Box(r.x1(), r.y1(), r.z2() - t + 1, r.x2(), r.y2(), r.z2());
		}
		fillCmd(strip, "minecraft:air");
		ToolHandler.shiftWand(d[0] * n, d[1] * n, d[2] * n);
		status = "Taşınıyor: " + n + " blok";
	}

	static void stack() {
		Box r = needRegion();
		if (r == null || tooBigForClone(r)) {
			return;
		}
		int[] d = dirVector();
		int n = Math.min(Math.max(count, 1), 50);
		int sx = d[0] != 0 ? (r.x2() - r.x1() + 1) * d[0] : 0;
		int sy = d[1] != 0 ? (r.y2() - r.y1() + 1) * d[1] : 0;
		int sz = d[2] != 0 ? (r.z2() - r.z1() + 1) * d[2] : 0;
		Box last = new Box(r.x1() + sx * n, r.y1() + sy * n, r.z1() + sz * n, r.x2() + sx * n, r.y2() + sy * n, r.z2() + sz * n);
		remember(r.union(last));
		for (int i = 1; i <= n; i++) {
			cloneCmd(r, r.x1() + sx * i, r.y1() + sy * i, r.z1() + sz * i);
		}
		status = "Yığınlanıyor: " + n + " kopya";
	}
}
