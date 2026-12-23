package com.trapicheocity.worldgen.city;

public record CityConfig(
        int cityHeight,
        int mesaRange,
        int mesaHeight,
        int aceraWidth,
        int stairWidth,
        int stairBottom,
        int stairTop,
        int stairLength,
        int lampHeight,
        /** Id del {@code MesaDistrictStyle} que construye sobre las mesetas ("taiga_village"; la ciudad futura será otro id). */
        String mesaStyle
) {
    public static CityConfig defaults() {
        int cityHeight = 64;
        int mesaRange = 5;
        int mesaHeight = 8;
        int aceraWidth = 3;
        int stairWidth = aceraWidth;
        int stairBottom = cityHeight + 1;
        int stairTop = cityHeight + mesaHeight - 1;
        int stairLength = stairTop - stairBottom;
        int lampHeight = cityHeight + 5;
        return new CityConfig(cityHeight, mesaRange, mesaHeight, aceraWidth, stairWidth,
                stairBottom, stairTop, stairLength, lampHeight, "taiga_village");
    }

    public int periodBlocks() {
        return mesaRange * 16;
    }

    public int mesaSizeBlocks() {
        return periodBlocks() - 16;
    }
}
