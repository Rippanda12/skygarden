package dev.rippanda12.skygarden;

/**
 * Garden plot geometry. The Garden is a 5x5 grid of 96x96 plots with the Barn in the
 * middle; the layout matches the Configure Plots menu (north up).
 */
public final class GardenPlots {
    public static final int PLOT_SIZE = 96;

    /** Plot numbers by [row][col]; 0 = Barn. */
    private static final int[][] LAYOUT = {
            {21, 13, 9, 14, 22},
            {15, 5, 1, 6, 16},
            {10, 2, 0, 3, 11},
            {17, 7, 4, 8, 18},
            {23, 19, 12, 20, 24},
    };

    /** Greenhouse 10x10 grid starts this many blocks into the plot on both axes. */
    public static final int GREENHOUSE_OFFSET = 43; // plot 5: x/z -101..-92 (verified in-world)
    public static final int GREENHOUSE_SIZE = 10;
    /** Soil layer of the greenhouse grid (podzol = locked slot). */
    public static final int GREENHOUSE_SOIL_Y = 73;

    private GardenPlots() {}

    /** {row, col} of a plot, or null if unknown. */
    public static int[] cell(int plot) {
        for (int r = 0; r < 5; r++)
            for (int c = 0; c < 5; c++)
                if (LAYOUT[r][c] == plot) return new int[]{r, c};
        return null;
    }

    /** Minimum block X of a plot (verified: plot 5 = -144). */
    public static int minX(int plot) {
        return (cell(plot)[1] - 2) * PLOT_SIZE - PLOT_SIZE / 2;
    }

    /** Minimum block Z of a plot. */
    public static int minZ(int plot) {
        return (cell(plot)[0] - 2) * PLOT_SIZE - PLOT_SIZE / 2;
    }

    /** Plot containing a block position, or -1 (Barn/outside). */
    public static int plotAt(int x, int z) {
        int c = Math.floorDiv(x + PLOT_SIZE / 2, PLOT_SIZE) + 2;
        int r = Math.floorDiv(z + PLOT_SIZE / 2, PLOT_SIZE) + 2;
        if (r < 0 || r > 4 || c < 0 || c > 4 || LAYOUT[r][c] == 0) return -1;
        return LAYOUT[r][c];
    }

    public static int greenhouseX(int plot, int col) {
        return minX(plot) + GREENHOUSE_OFFSET + col;
    }

    public static int greenhouseZ(int plot, int row) {
        return minZ(plot) + GREENHOUSE_OFFSET + row;
    }
}
