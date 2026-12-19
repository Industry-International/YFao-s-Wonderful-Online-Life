"""从已保存的主世界区块提取峡谷剖面和表面统计；复用服务端验收的 NBT 读取。"""
import argparse
import json
from collections import deque
from itertools import groupby
from statistics import median
from pathlib import Path

import numpy as np

from test_comment_canyon import AIR, BIOME, ROOT, SEED, World, generate

ECHO = "yfaos_wonderful_online_life:echo_rock"


def section_values(container, size, minimum):
    palette = container["palette"]
    if len(palette) == 1:
        return np.zeros(size, dtype=np.int32)
    bits = max(minimum, (len(palette) - 1).bit_length())
    words = np.asarray(container["data"], dtype=np.int64).view(np.uint64)
    offsets = np.arange(64 // bits, dtype=np.uint64) * bits
    return ((words[:, None] >> offsets) & ((1 << bits) - 1)).ravel()[:size].astype(np.int32)


MIN_Y = -32
MAX_Y = 191


def load_window(world, x0, z0, size=512):
    # 覆盖 Y=-32..191。只考察岩壁附近，区分空气、陶瓦、回声岩及其他地表。
    volume = np.zeros((MAX_Y - MIN_Y + 1, size, size), dtype=np.uint8)
    biome = np.zeros(((MAX_Y - MIN_Y + 1) // 4, size // 4, size // 4), dtype=bool)
    rocks = {}
    for dz in range(size // 16):
        for dx in range(size // 16):
            x, z = 16 * dx, 16 * dz
            chunk = world.chunk((x0 + x) // 16, (z0 + z) // 16)
            if chunk is None:
                raise ValueError(f"区块未完整生成：{x0+x}, {z0+z}")
            for sy in range(MIN_Y // 16, MAX_Y // 16 + 1):
                section = chunk.get(sy, {})
                y = 16 * sy - MIN_Y
                if "biomes" in section:
                    b = section["biomes"]
                    flags = np.array([str(name) == BIOME for name in b["palette"]])
                    biome[y//4:y//4+4, z//4:z//4+4, x//4:x//4+4] = flags[section_values(b, 64, 1)].reshape(4, 4, 4)
                if "block_states" not in section:
                    continue
                b = section["block_states"]
                names = [str(entry["Name"]).removeprefix("minecraft:") for entry in b["palette"]]
                values = np.array([0 if n in AIR else 2 if n.endswith("terracotta") else
                                   3 if n == ECHO else 4 if n in ("water", "lava") else 1 for n in names], dtype=np.uint8)
                states = section_values(b, 4096, 4).reshape(16, 16, 16)
                volume[y:y+16, z:z+16, x:x+16] = values[states]
                if ECHO in names:
                    for iy, iz, ix in np.argwhere(values[states] == 3).tolist():
                        entry = b["palette"][int(states[iy, iz, ix])]["Properties"]
                        rocks[(x0+x+ix, y+iy+MIN_Y, z0+z+iz)] = (int(entry["reply"]), str(entry["facing"]))
    return volume, biome, rocks


def routes(v, mask, origin):
    """在真实岩面上搜索双向可走的路线，不假定谷线、层数、绝对 Y 或岩台周期。"""
    x0, z0 = origin
    walk = (v[:-3] == 2) & (v[1:-2] == 0) & (v[2:-1] == 0) & (v[3:] == 0)
    cells = {(x+x0, y+MIN_Y, z+z0) for y, z, x in np.argwhere(walk & mask).tolist()}
    candidates = []
    for start in sorted(cells, key=lambda p: (p[1], p[0], p[2])):
        if start[1] > 45:
            break
        if start not in cells:
            continue
        queue = deque([start])
        cells.remove(start)
        prev = {start: None}
        highest = start
        while queue:
            x, y, z = queue.popleft()
            if y > highest[1]:
                highest = x, y, z
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                for dy in (0, 1, -1):
                    neighbor = x + dx, y + dy, z + dz
                    if neighbor in cells:
                        cells.remove(neighbor)
                        prev[neighbor] = x, y, z
                        queue.append(neighbor)
        if len(prev) < 32:
            continue
        path = []
        point = highest
        while point is not None:
            path.append(point)
            point = prev[point]
        chunks = len({(x//16, z//16) for x, _, z in path})
        drop = highest[1] - start[1]
        # 沿实际路线走过至少五格的等高段计为平台；排除谷底并对相同高度去重。
        shelves = sorted({y for y, run in groupby(path, key=lambda p: p[1])
                          if y >= start[1] + 4 and len(list(run)) >= 5})
        passed = highest[1] >= 60 and drop >= 50 and chunks >= 2 and len(shelves) >= 4
        candidates.append(dict(bottom=start, entry=highest, shelves=shelves, depth=drop, chunks=chunks,
                               max_step=max(abs(a[1]-b[1]) for a, b in zip(path, path[1:])) if drop else 0,
                               steps=len(path)-1, passed=passed, path=path))
    return sorted(candidates, key=lambda row: (row["passed"], row["depth"]), reverse=True)


def analyse(run):
    data = json.loads((run / "sample.json").read_text(encoding="utf8"))
    seed = data["seed"]
    x0 = min(box[0] for box in data["boxes"])
    z0 = min(box[1] for box in data["boxes"])
    size = max(box[2] for box in data["boxes"]) - x0 + 1
    if x0 % 16 or z0 % 16 or size != max(box[3] for box in data["boxes"]) - z0 + 1 or size not in (256, 512):
        raise ValueError("只接受区块对齐的 256 或 512 格方形样本")
    world = World(run / "canyon" / "region")
    v, b, rocks = load_window(world, x0, z0, size)
    zz, xx = np.indices((size, size))
    rock = v == 2
    solid = (v != 0) & (v != 3)
    surface = MAX_Y - np.argmax(solid[::-1], axis=0)
    valid = solid.any(axis=0) & ~solid[-1]
    surface[~valid] = MIN_Y
    # 被下切的谷底可能属于洞穴群系；固定 Y 也会漏掉高地。查询整列地上群系。
    mask = b[(64-MIN_Y)//4:].any(axis=0)[zz//4, xx//4] & valid
    top = surface - MIN_Y
    active = mask & rock[top, zz, xx]
    # 悬挑和天然洞穴也能命中，保留坐标供人工复核。
    caps = active & (top >= 4)
    for n in range(4):
        caps &= rock[top-n, zz, xx]
    caps &= v[top-4, zz, xx] == 0
    groups = complete = 0
    for (rx, ry, rz), (reply, facing) in rocks.items():
        if reply != 0:
            continue
        step = 1 if facing == "east" else -1
        if not (x0 <= rx-3*step < x0+size and z0+4 <= rz < z0+size-6):
            continue
        groups += 1
        if (rocks.get((rx-step, ry-5, rz+6)) == (1, facing)
                and rocks.get((rx-3*step, ry-10, rz-4)) == (2, facing)):
            complete += 1
    cliffs = seams = 0
    largest = (0, None)
    for axis in (0, 1):
        dz, dx = int(axis == 0), int(axis == 1)
        diff = abs(np.diff(surface, axis=axis))
        near = active | np.roll(active, -1, axis=axis)
        sel = (slice(None, size-dz), slice(None, size-dx))
        valid_pair = valid & np.roll(valid, -1, axis=axis)
        delta = np.where((near & valid_pair)[sel], diff, 0)
        cliffs += int((delta >= 10).sum())
        seams += int(((delta >= 10) & ((zz if dz else xx)[sel] % 16 == 15)).sum())
        iz, ix = map(int, np.unravel_index(delta.argmax(), delta.shape))
        if delta[iz, ix] > largest[0]:
            largest = (int(delta[iz, ix]), [x0+ix, z0+iz, dx, dz])
    examples = [[ix+x0, int(surface[iz, ix]), iz+z0] for iz, ix in np.argwhere(caps)[:8].tolist()]
    paths = routes(v, mask, (x0, z0))
    stats = dict(seed=seed, origin=[x0, z0], size=size, canyon=int(mask.sum()), caps=int(caps.sum()),
                 examples=examples, cliffs=cliffs, seams=seams, largest=largest, full=complete, upper=groups,
                 rock_count=len(rocks), candidates=len(paths), located=data["located"], seconds=data["seconds"])
    stats["pass"] = sum(row["passed"] for row in paths)
    stats["rocks"] = sorted([*xyz, *state] for xyz, state in rocks.items())
    stats["longest_drop"] = max((row["depth"] for row in paths), default=0)
    if seed == SEED:
        stats["reference"] = bool(stats["pass"] and complete and complete == groups and len(rocks) == 3 * complete)
        (run / "route-12345.json").write_text(json.dumps(paths[0] if paths else {}, indent=2), encoding="utf8")
    (run / "routes.json").write_text(json.dumps(paths, indent=2), encoding="utf8")
    np.savez_compressed(run/'surface.npz', height=surface.astype(np.int16), mask=mask, caps=caps, volume=v)
    (run/'surface.json').write_text(json.dumps(stats, ensure_ascii=False, indent=2), encoding="utf8")
    print(run, {k: v for k, v in stats.items() if k not in ("examples", "rocks")}, flush=True)
    world.chunk.cache_clear()
    world.block.cache_clear()
    return stats


def compare(before, after, reverse):
    """同种子同坐标对比。只把明确的回归作为失败，地表异常计数供定位。"""
    def read(folder, filename):
        return json.loads((folder / filename).read_text(encoding="utf8"))

    a, b = (read(folder, "surface.json") for folder in (before, after))
    if a["seed"] != b["seed"] or a["located"] != b["located"] or a["origin"] != b["origin"] or a["size"] != b["size"]:
        raise ValueError("种子或定位不同，无法逐列对照")
    # 最低可达点可能因流体或滴水石改变。逐格复查旧路线，不用终点代替通行性。
    current = World(after / "canyon" / "region")
    lost = [row["bottom"] for row in read(before, "routes.json")
            if row["passed"] and not all(current.stands(*p) for p in row["path"])]
    current.block.cache_clear()
    current.chunk.cache_clear()
    missing = sorted(set(map(tuple, a["rocks"])) - set(map(tuple, b["rocks"])))
    result = {"seed": a["seed"], "lost_paths": lost, "lost_rocks": missing}
    for key in ("caps", "cliffs", "seams", "pass", "candidates", "full", "upper", "seconds"):
        result[key] = [a[key], b[key]]
    failed = bool(lost or missing or b.get("reference") is False)
    with np.load(before / "surface.npz") as old, np.load(after / "surface.npz") as new:
        result["new_caps"] = int((~old["caps"] & new["caps"]).sum())
        if reverse:
            # 保留全窗口的严格比较，同时定位是否涉及峡谷表面或岩台。
            changes = {k: int(np.count_nonzero(old[k] != new[k])) for k in ("height", "mask", "volume")}
            canyon = old["mask"] | new["mask"]
            changes["canyon_height"] = int(np.count_nonzero(canyon & (old["height"] != new["height"])))
            changes["terracotta"] = int(np.count_nonzero((old["volume"] == 2) != (new["volume"] == 2)))
            changes["routes"] = read(before, "routes.json") != read(after, "routes.json")
            result["changes"] = changes
            failed |= any(changes.values()) or a["rocks"] != b["rocks"]
    print(json.dumps(result, ensure_ascii=False))
    return not failed


def benchmark(output, baseline):
    """只测首批 256 个区块，避开跨批次卸载与加载的等待。"""
    samples = {"before": [], "after": []}
    for iteration in range(3):
        for label, project in (("before", baseline), ("after", ROOT)):
            run = output / f"{label}-{iteration + 1}"
            run.mkdir(parents=True, exist_ok=False)
            generate(run, project=project, first_batch=True)
            sample = json.loads((run / "sample.json").read_text(encoding="utf8"))
            if sample["retries"] or sample["boxes"] != [[-5184, -4608, -4929, -4353]]:
                raise RuntimeError(f"重试或定位偏移，计时无效：{run}")
            samples[label].append(sample["seconds"])
            print(label, samples[label], flush=True)
    change = median(samples["after"]) / median(samples["before"]) - 1
    print(f"采样耗时中位数变化：{change:+.1%}")
    return change <= 0.10


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    actions = parser.add_subparsers(dest="action", required=True)
    fresh = actions.add_parser("generate", help="每个种子创建独立专用服存档，并在停服后分析")
    fresh.add_argument("output", type=Path)
    fresh.add_argument("--seeds", nargs="+", type=int, default=[SEED, 0, 42, -12345, 20261220])
    fresh.add_argument("--corner", nargs=2, type=int, metavar=("X", "Z"), help="指定 256 格取样窗口西北角")
    fresh.add_argument("--project", type=Path, default=ROOT, help="生成所用代码的仓库目录")
    fresh.add_argument("--reverse", action="store_true", help="反转加载批次")
    scan = actions.add_parser("analyse", help="只读取已有存档并重新生成报告")
    scan.add_argument("runs", type=Path, nargs="+")
    diff = actions.add_parser("compare", help="比较两份已分析的同种子样本")
    diff.add_argument("before", type=Path)
    diff.add_argument("after", type=Path)
    diff.add_argument("--reverse", action="store_true", help="要求两份地形分类逐格相同")
    bench = actions.add_parser("benchmark", help="交替计时旧版和当前版本各三次")
    bench.add_argument("output", type=Path)
    bench.add_argument("--baseline", type=Path, required=True)
    args = parser.parse_args()
    if args.action == "generate":
        box = None
        if args.corner:
            x, z = args.corner
            if x % 16 or z % 16:
                parser.error("窗口西北角必须对齐区块")
            box = (x, z, x + 255, z + 255)
        for seed in args.seeds:
            run = args.output.resolve() / str(seed)
            run.mkdir(parents=True, exist_ok=False)
            generate(run, seed, reverse=args.reverse, project=args.project.resolve(), sample_box=box)
            analyse(run)
    elif args.action == "analyse":
        for run in args.runs:
            analyse(run)
    elif args.action == "benchmark":
        if not benchmark(args.output.resolve(), args.baseline.resolve()):
            raise SystemExit(1)
    elif not compare(args.before, args.after, args.reverse):
        raise SystemExit(1)


if __name__ == "__main__":
    main()
