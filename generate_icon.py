#!/usr/bin/env python3
"""Draw the mod's 128x128 icon: a digger's face under its yellow hard hat, lamp lit, against dark stone.

Cut pixel for pixel from the digger's own skin (generate_textures.py writes it) and vanilla's stone,
laid on a 16x16 grid and scaled up eight times, never smoothed, so it still reads at 32 pixels in the
mod list. Pure stdlib; re-running gives identical bytes.

Usage: python3 generate_icon.py [path/to/minecraft-client.jar]
"""

import os

from generate_textures import ASSETS, HOUSING, LENS, ROLES, find_jar, read_png, shade, vanilla, write_png

SCALE = 8
GRID = 16
OUTLINE = (20, 16, 14, 255)


def main():
    jar = find_jar()
    with open(os.path.join(ASSETS, "textures/entity/miner/digger.png"), "rb") as f:
        skin = read_png(f.read())
    stone = vanilla(jar, "block/stone.png")
    hat = ROLES["digger"]["hat"]

    grid = [[None] * GRID for _ in range(GRID)]

    # Dome, three rows high and ten wide, its lamp in the middle.
    for y in range(1, 4):
        for x in range(3, 13):
            grid[y][x] = shade(hat, 1.12 if y == 1 else 1.0)
    for y in (2, 3):
        grid[y][7] = LENS
        grid[y][8] = LENS
    grid[1][7] = HOUSING
    grid[1][8] = HOUSING
    # Brim.
    for x in range(2, 14):
        grid[4][x] = shade(hat, 0.8)
    # Face: the skin's front, below its painted hat band.
    for y in range(9):
        for x in range(8):
            grid[5 + y][4 + x] = skin[9 + y][8 + x]
    # Nose, standing out of the face.
    for y in range(4):
        for x in range(2):
            grid[11 + y][7 + x] = skin[2 + y][26 + x]
    # Shirt collar at the bottom edge.
    for y in (14, 15):
        for x in range(3, 13):
            if grid[y][x] is None:
                grid[y][x] = skin[27][22 + (x - 3) % 8]

    # A dark outline round everything drawn, so the shape holds at small sizes.
    drawn = {(x, y) for y in range(GRID) for x in range(GRID) if grid[y][x] is not None}
    for x, y in list(drawn):
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            nx, ny = x + dx, y + dy
            if 0 <= nx < GRID and 0 <= ny < GRID and (nx, ny) not in drawn:
                grid[ny][nx] = OUTLINE

    rows = []
    for py in range(GRID * SCALE):
        row = []
        for px in range(GRID * SCALE):
            cell = grid[py // SCALE][px // SCALE]
            if cell is None:
                cell = shade(stone[(py // 4) % 16][(px // 4) % 16], 0.45)
            row.append(cell)
        rows.append(row)
    write_png(os.path.join(ASSETS, "icon.png"), rows)
    print("wrote icon.png")


if __name__ == "__main__":
    main()
