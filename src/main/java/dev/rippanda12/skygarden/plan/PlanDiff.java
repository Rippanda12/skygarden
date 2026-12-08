package dev.rippanda12.skygarden.plan;

/**
 * Now vs plan for one greenhouse. Arrays are indexed by cell (row * 10 + col) and hold
 * SkyShards names, null for nothing.
 */
public record PlanDiff(CellState[] cells, int keep, int plant, int clear, int spots) {
    public static PlanDiff of(boolean[] unlocked, String[] now, String[] plant, String[] spot) {
        CellState[] cells = new CellState[unlocked.length];
        int keep = 0, toPlant = 0, clear = 0, spots = 0;
        for (int i = 0; i < cells.length; i++) {
            CellState s = state(unlocked[i], now[i], plant[i], spot[i]);
            cells[i] = s;
            switch (s) {
                case KEEP -> keep++;
                case PLANT -> toPlant++;
                case CLEAR -> clear++;
                case SPOT, MUTATION -> spots++;
                default -> { }
            }
        }
        return new PlanDiff(cells, keep, toPlant, clear, spots);
    }

    private static CellState state(boolean unlocked, String now, String plant, String spot) {
        if (!unlocked) return CellState.LOCKED;
        if (spot != null) {
            if (spot.equals(now)) return CellState.MUTATION;
            return now == null ? CellState.SPOT : CellState.CLEAR;
        }
        if (plant != null) {
            if (plant.equals(now)) return CellState.KEEP;
            return now == null ? CellState.PLANT : CellState.CLEAR;
        }
        return now != null ? CellState.IDLE : CellState.EMPTY;
    }
}
