package com.example.craftassistant.farm;

final class FarmLayout {
    enum Cell { BED, WATER, LIGHT }
    static Cell cell(int x,int z) {
        if (x==4 && z==4) return Cell.WATER;
        if ((x==2 || x==6) && (z==2 || z==6)) return Cell.LIGHT;
        return Cell.BED;
    }
    static boolean fits(FarmConfig.Zone z) {
        return z.maxX()-z.minX()==8 && z.maxZ()-z.minZ()==8 && z.minY()==z.maxY()
                && z.crop().kind==FarmRules.Kind.FIELD;
    }
    private FarmLayout() {}
}
