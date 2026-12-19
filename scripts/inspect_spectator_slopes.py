"""从专用服存档检测围观坡地与峡谷的相邻关系、过渡宽度和地表组成。"""
import argparse
import json
from collections import Counter
from pathlib import Path

from test_comment_canyon import BIOME, World

SLOPES = "yfaos_wonderful_online_life:spectator_slopes"


def inspect(run):
    sample = json.loads((run / "sample.json").read_text(encoding="utf-8"))
    world = World(run / "canyon" / "region")
    grid = {}
    for x1, z1, x2, z2 in sample["boxes"]:
        for z in range(z1, z2+1, 4):
            for x in range(x1, x2+1, 4):
                biome = world.biome(x, 100, z)
                if not biome:
                    raise ValueError(f"缺少完整区块：{x},{z}")
                grid[x, z] = biome
    counts = Counter(grid.values())
    sections = []
    for (x, z), biome in grid.items():
        if biome != BIOME:
            continue
        for dx, dz in ((4, 0), (0, 4), (-4, 0), (0, -4)):
            px, pz = x + dx, z + dz
            while grid.get((px, pz)) == SLOPES:
                px, pz = px + dx, pz + dz
            neighbour = grid.get((px, pz), "")
            width = abs(px-x) + abs(pz-z) - 4
            if width <= 0 or not neighbour.startswith("minecraft:"):
                continue
            if any(tag in neighbour for tag in ("ocean", "river", "beach", "shore", "caves", "deep_dark")):
                continue
            sections.append(dict(land=[px, pz], biome=neighbour, canyon=[x, z], width=width))
    matches = [s for s in sections if 64 <= s["width"] <= 128]
    # 取样群系网格的正上方地表；忽略水下、洞穴和未到达地表的群系柱。
    surfaces = Counter()
    cover = {}
    for (x, z), biome in grid.items():
        if biome != SLOPES:
            continue
        for y in range(175, 63, -1):
            name = world.block(x, y, z)
            if name not in ("short_grass", "tall_grass", "dead_bush", "air", "cave_air", "void_air"):
                if world.biome(x, y+1, z) == SLOPES and name not in ("water", "lava"):
                    cover[x, z] = name
                    surfaces[name] += 1
                break
    # 按陆地 -> 峡谷顺序检查同一条剖面，避免用相隔很远的三块地表冒充过渡。
    graded = []
    for line in matches:
        x, z = line["land"]
        cx, cz = line["canyon"]
        n = line["width"] // 4 + 1
        dx, dz = (cx - x) // n, (cz - z) // n
        stage = 0
        layers = ({"grass_block", "sand", "coarse_dirt"}, {"red_sand", "red_sandstone"},
                  {"terracotta", "orange_terracotta"})
        for i in range(1, n):
            if cover.get((x + dx*i, z + dz*i)) in layers[stage]:
                stage += 1
                if stage == len(layers):
                    graded.append(line)
                    break
    report = dict(seed=sample["seed"], canyon=counts[BIOME], slopes=counts[SLOPES],
                  complete=len(sections), in_range=len(matches), graded=len(graded), surfaces=surfaces, transects=sections)
    (run / "slopes.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    print({k: v for k, v in report.items() if k != "transects"})
    print(graded[:2])
    if not graded:
        raise RuntimeError("未在取样窗口中确认完整的草地、红沙、陶瓦与峡谷过渡")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("run", type=Path)
    inspect(parser.parse_args().run)
