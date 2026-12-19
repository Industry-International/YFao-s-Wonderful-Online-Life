"""从已保存的主世界区块提取峡谷剖面和表面统计；复用服务端验收的 NBT 读取。"""
import argparse
import json
from statistics import median
from pathlib import Path

import numpy as np

from test_comment_canyon import AIR, BIOME, ROOT, SEED, World, generate, inspect, route, standing_decks

ECHO = "yfaos_wonderful_online_life:echo_rock"


def section_values(container, size, minimum):
    palette = container["palette"]
    if len(palette) == 1:
        return np.zeros(size, dtype=np.int32)
    bits = max(minimum, (len(palette) - 1).bit_length())
    words = np.asarray(container["data"], dtype=np.int64).view(np.uint64)
    offsets = np.arange(64 // bits, dtype=np.uint64) * bits
    return ((words[:, None] >> offsets) & ((1 << bits) - 1)).ravel()[:size].astype(np.int32)


def load_window(world, x0, z0):
    # 覆盖 Y=48..191。只考察岩壁附近，区分空气、陶瓦、回声岩及其他地表。
    volume = np.zeros((144, 512, 512), dtype=np.uint8)
    biome = np.zeros((36, 128, 128), dtype=bool)
    rocks = {}
    for dz in range(32):
        for dx in range(32):
            x, z = 16 * dx, 16 * dz
            chunk = world.chunk((x0 + x) // 16, (z0 + z) // 16)
            if chunk is None:
                raise ValueError(f"区块未完整生成：{x0+x}, {z0+z}")
            for sy in range(3, 12):
                section = chunk.get(sy, {})
                y = 16 * (sy - 3)
                if "biomes" in section:
                    b = section["biomes"]
                    flags = np.array([str(name) == BIOME for name in b["palette"]])
                    biome[y//4:y//4+4, z//4:z//4+4, x//4:x//4+4] = flags[section_values(b, 64, 1)].reshape(4, 4, 4)
                if "block_states" not in section:
                    continue
                b = section["block_states"]
                names = [str(entry["Name"]).removeprefix("minecraft:") for entry in b["palette"]]
                values = np.array([0 if n in AIR else 2 if n.endswith("terracotta") else
                                   3 if n == ECHO else 1 for n in names], dtype=np.uint8)
                states = section_values(b, 4096, 4).reshape(16, 16, 16)
                volume[y:y+16, z:z+16, x:x+16] = values[states]
                if ECHO in names:
                    for iy, iz, ix in np.argwhere(values[states] == 3).tolist():
                        entry = b["palette"][int(states[iy, iz, ix])]["Properties"]
                        rocks[(x0+x+ix, y+iy+48, z0+z+iz)] = (int(entry["reply"]), str(entry["facing"]))
    return volume, biome, rocks


def routes(world, located, seed):
    """统计所有完整窗口；把群系边缘、条件不足和断路分开。"""
    lx, _, lz = located
    left, top = (lx // 16 - 16) * 16, (lz // 16 - 16) * 16
    candidates = []
    for center in range(left+23, left+489):
        if (center + seed % 80) % 80:
            continue
        for side in (1, -1):
            for z0 in range(top+23, top+489):
                if (z0 + seed % 80 + (10 if side < 0 else 0)) % 48:
                    continue
                if not any(world.biome(center + side*r, y, z0) == BIOME
                           for r in (0, 8, 14, 20) for y in (69, 84, 96)):
                    continue
                levels = standing_decks(world, center, z0, side, 68)
                path = route(world, center, z0, side, 68, levels) if all(levels) else None
                chunks = {(x // 16, z // 16) for x, _, z, _ in path or []}
                drop = max((a[1] - b[1] for a, b in zip(path, path[1:])), default=0) if path else None
                candidates.append(dict(center=center, z=z0, side=side, decks=list(map(len, levels)),
                                       steps=len(path) - 1 if path else None, chunks=len(chunks),
                                       max_drop=drop, passed=len(chunks) >= 2 and drop <= 1))
    return candidates


def analyse(run):
    data = json.loads((run / "sample.json").read_text(encoding="utf8"))
    x, _, z = data["located"]
    seed = data["seed"]
    x0, z0 = (x // 16 - 16) * 16, (z // 16 - 16) * 16
    world = World(run / "canyon" / "region")
    v, b, rocks = load_window(world, x0, z0)
    zz, xx = np.indices((512, 512))
    rock = (v == 2)
    solid = (v == 1) | rock
    surface = 191 - np.argmax(solid[::-1], axis=0)
    # 取样底以下的深洞按无有效地面处理，不能把全空列误记成最高层。
    valid = solid.any(axis=0) & ~solid[-1]
    surface[~valid] = 48
    mask = b[np.clip((surface - 48) // 4, 0, 35), zz // 4, xx // 4]
    mask &= valid
    distance = abs((xx + x0 + seed % 80 + 40) % 80 - 40)
    wall = mask & (distance >= 16) & (distance <= 23)
    # 没有设计岩台的外壁，寻找按整形厚度悬在空气上的四层陶瓦。
    caps = wall & (surface >= 78) & (surface <= 92)
    for n in range(4):
        caps &= rock[surface-48-n, zz, xx]
    caps &= v[surface-52, zz, xx] == 0
    groups = complete = 0
    for (rx, ry, rz), (reply, facing) in rocks.items():
        if reply != 0:
            continue
        step = 1 if facing == "east" else -1
        if not (x0 <= rx-3*step < x0+512 and z0+4 <= rz < z0+506):
            continue
        groups += 1
        if (rocks.get((rx-step, ry-5, rz+6)) == (1, facing)
                and rocks.get((rx-3*step, ry-10, rz-4)) == (2, facing)):
            complete += 1
    cliffs = seams = 0
    largest = (0, None)
    active = mask & (distance <= 23) & rock[surface-48, zz, xx]
    for axis in (0, 1):
        dz, dx = int(axis == 0), int(axis == 1)
        diff = abs(np.diff(surface, axis=axis))
        near = active | np.roll(active, -1, axis=axis)
        sel = (slice(None, 512-dz), slice(None, 512-dx))
        valid_pair = valid & np.roll(valid, -1, axis=axis)
        delta = np.where((near & valid_pair)[sel], diff, 0)
        cliffs += int((delta >= 10).sum())
        seams += int(((delta >= 10) & ((zz if dz else xx)[sel] % 16 == 15)).sum())
        iz, ix = map(int, np.unravel_index(delta.argmax(), delta.shape))
        if delta[iz, ix] > largest[0]:
            largest = (int(delta[iz, ix]), [x0+ix, z0+iz, dx, dz])
    examples = [[ix+x0, int(surface[iz, ix]), iz+z0] for iz, ix in np.argwhere(caps)[:8].tolist()]
    paths = routes(world, data["located"], seed)
    stats = dict(seed=seed, origin=[x0, z0], canyon=int(mask.sum()), caps=int(caps.sum()), examples=examples,
                 cliffs=cliffs, seams=seams, largest=largest, full=complete, upper=groups, rock_count=len(rocks))
    stats["candidates"] = len(paths)
    stats["pass"] = sum(row["passed"] for row in paths)
    stats["located"] = data["located"]
    stats["seconds"] = data["seconds"]
    stats["rocks"] = sorted([*xyz, *state] for xyz, state in rocks.items())
    (run / "routes.json").write_text(json.dumps(paths, indent=2), encoding="utf8")
    np.savez_compressed(run/'surface.npz', height=surface.astype(np.int16), mask=mask, caps=caps, volume=v)
    if seed == SEED:
        try:
            baseline = inspect(world, data["located"])
            stats["reference"] = True
        except RuntimeError as exc:
            baseline = {"error": str(exc)}
            stats["reference"] = False
        (run / "route-12345.json").write_text(json.dumps(baseline, ensure_ascii=False, indent=2), encoding="utf8")
    (run/'surface.json').write_text(json.dumps(stats, ensure_ascii=False, indent=2), encoding="utf8")
    print(run, {k: v for k, v in stats.items() if k not in ("examples", "rocks")}, flush=True)
    world.chunk.cache_clear()
    world.block.cache_clear()


def compare(before, after, reverse):
    """同种子同坐标对比。只把明确的回归作为失败，地表异常计数供定位。"""
    def read(folder, filename):
        return json.loads((folder / filename).read_text(encoding="utf8"))

    def passed(folder):
        return {(r["center"], r["z"], r["side"]) for r in read(folder, "routes.json") if r["passed"]}

    a, b = (read(folder, "surface.json") for folder in (before, after))
    if a["seed"] != b["seed"] or a["located"] != b["located"] or a["origin"] != b["origin"]:
        raise ValueError("种子或定位不同，无法逐列对照")
    lost = sorted(passed(before) - passed(after))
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
            generate(run, survey=True, project=project, first_batch=True)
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
        for seed in args.seeds:
            run = args.output.resolve() / str(seed)
            run.mkdir(parents=True, exist_ok=False)
            generate(run, seed, survey=True, reverse=args.reverse, project=args.project.resolve())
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
