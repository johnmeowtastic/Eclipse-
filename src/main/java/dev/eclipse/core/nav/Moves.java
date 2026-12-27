package dev.eclipse.core.nav;

public final class Moves {
    private Moves() {}

    public interface Sink { void accept(int nx, int ny, int nz, double baseCost); }

    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
    public static final int MAX_DROP = 3;

    public static void forEach(NavGrid g, int x, int y, int z, Sink sink) {
        for (int[] d : DIRS) {
            int nx = x + d[0], nz = z + d[1];
            boolean diag = d[0] != 0 && d[1] != 0;
            if (diag) {

                if (!g.passable(x + d[0], y, z) || !g.passable(x + d[0], y + 1, z)
                        || !g.passable(x, y, z + d[1]) || !g.passable(x, y + 1, z + d[1])) continue;
            }
            double base = diag ? 1.4142 : 1.0;

            if (g.standable(nx, y, nz)) {
                sink.accept(nx, y, nz, base);
            } else if (!diag && g.get(nx, y, nz) == NavGrid.SOLID) {

                if (g.passable(x, y + 2, z) && g.standable(nx, y + 1, nz)) sink.accept(nx, y + 1, nz, base + 2.0);
            } else if (!diag && g.passable(nx, y, nz) && g.passable(nx, y + 1, nz)) {

                for (int dy = 1; dy <= MAX_DROP; dy++) {
                    int ny = y - dy;
                    if (g.standable(nx, ny, nz)) { sink.accept(nx, ny, nz, base + 0.25 * dy); break; }
                    if (!g.passable(nx, ny, nz)) break;
                }
            }
        }
    }
}
