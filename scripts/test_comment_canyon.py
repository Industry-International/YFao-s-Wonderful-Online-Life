"""运行评论区峡谷服务端验收。需要 Python 3.10+、nbtlib 2.0.4 和 JDK 21。"""

import gzip
import io
import json
import os
import re
import secrets
import signal
import socket
import struct
import subprocess
import tempfile
import time
import zlib
from collections import deque
from functools import lru_cache
from pathlib import Path

import nbtlib


ROOT = Path(__file__).resolve().parents[1]
BIOME = "yfaos_wonderful_online_life:comment_canyon"
SEED = 12345
AIR = {"air", "cave_air", "void_air", "short_grass", "dead_bush"}
ROCK = {"stone", "dirt", "coarse_dirt", "grass_block", "sandstone", "red_sandstone", "sand", "red_sand"}


def unpack(data, index, bits):
    per_long = 64 // bits
    return int(data[index // per_long]) >> (index % per_long * bits) & ((1 << bits) - 1)


def palette_value(container, index, minimum):
    palette = container["palette"]
    if len(palette) == 1:
        return palette[0]
    return palette[unpack(container["data"], index, max(minimum, (len(palette) - 1).bit_length()))]


class World:
    def __init__(self, region):
        self.region = region

    @lru_cache(maxsize=512)
    def chunk(self, cx, cz):
        path = self.region / f"r.{cx // 32}.{cz // 32}.mca"
        if not path.exists():
            return None
        with path.open("rb") as stream:
            stream.seek(4 * (cx % 32 + 32 * (cz % 32)))
            sector = int.from_bytes(stream.read(3), "big")
            if not sector:
                return None
            stream.seek(sector * 4096)
            length, compression = struct.unpack(">IB", stream.read(5))
            decode = {1: gzip.decompress, 2: zlib.decompress, 3: bytes}[compression]
            data = nbtlib.File.parse(io.BytesIO(decode(stream.read(length - 1))))
        if data["Status"] != "minecraft:full":
            return None
        return {int(s["Y"]): s for s in data["sections"]}

    @lru_cache(maxsize=250_000)
    def block(self, x, y, z):
        chunk = self.chunk(x // 16, z // 16)
        if not chunk:
            return "unloaded"
        container = chunk.get(y // 16, {}).get("block_states")
        if container is None:
            return "air"
        index = x % 16 + 16 * (z % 16) + 256 * (y % 16)
        return str(palette_value(container, index, 4)["Name"]).removeprefix("minecraft:")

    def biome(self, x, y, z):
        chunk = self.chunk(x // 16, z // 16)
        container = chunk.get(y // 16, {}).get("biomes") if chunk else None
        if container is None:
            return ""
        index = x % 16 // 4 + 4 * (z % 16 // 4) + 16 * (y % 16 // 4)
        return str(palette_value(container, index, 1))

    def stands(self, x, y, z):
        support = self.block(x, y, z)
        return (support in ROCK or support.endswith("terracotta")) and all(
            self.block(x, y + dy, z) in AIR for dy in (1, 2, 3))


def rcon(port, password, command, timeout=60):
    with socket.create_connection(("127.0.0.1", port), timeout=timeout) as connection:
        with connection.makefile("rb") as stream:
            def exchange(kind, value):
                payload = struct.pack("<ii", 1, kind) + value.encode("utf-8") + b"\0\0"
                connection.sendall(struct.pack("<i", len(payload)) + payload)
                size, = struct.unpack("<i", stream.read(4))
                packet = stream.read(size)
                request, response_type = struct.unpack_from("<ii", packet)
                if request != 1:
                    raise RuntimeError("RCON 请求失败")
                return response_type, packet[8:-2].decode("utf-8")

            exchange(3, password)
            return exchange(2, command)[1]


def available_port():
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


def survey_boxes(located, seed):
    """对齐区块，4 批覆盖 512×512；固定旧验收区域也要完整落盘。"""
    x, _, z = located
    left, top = (x // 16 - 16) * 16, (z // 16 - 16) * 16
    for dx in range(0, 512, 256):
        for dz in range(0, 512, 256):
            yield left + dx, top + dz, left + dx + 255, top + dz + 255
    if seed == SEED:
        yield -5264, -4608, -5025, -4385
        yield -5024, -4608, -4913, -4385


def wait_for_box(command, box):
    """轮询确认整个矩形可读取；一次加载请求超时后，重新申请并从头检测。"""
    x1, z1, x2, z2 = box
    bounds = " ".join(map(str, box))

    def ready_now(check):
        while not re.search(r"The time is \d+", command(check, log=False)):
            if time.monotonic() >= deadline:
                return False
            time.sleep(0.25)
        return True

    for attempt in range(2):
        if attempt:
            command("forceload remove " + bounds)
            time.sleep(1)
        result = command("forceload add " + bounds)
        if not result.lower().startswith("marked"):
            raise RuntimeError(result)
        deadline = time.monotonic() + 90
        for cx in range(x1 // 16, x2 // 16 + 1):
            ready = " ".join(f"if loaded {cx * 16} 80 {cz * 16}" for cz in range(z1 // 16, z2 // 16 + 1))
            check = f"execute {ready} run time query gametime"
            if not ready_now(check):
                break
        else:
            return attempt
    raise TimeoutError(f"区块未就绪：{cx}, {z1//16}..{z2//16}")


def generate(run, seed=SEED, survey=False, reverse=False, project=None, first_batch=False):
    project = project or ROOT
    password = secrets.token_hex(16)
    port = available_port()
    (run / "eula.txt").write_text("eula=true\n", encoding="ascii")
    (run / "server.properties").write_text(
        f"server-ip=127.0.0.1\nserver-port=0\nenable-rcon=true\nrcon.port={port}\nrcon.password={password}\n"
        f"level-name=canyon\nlevel-seed={seed}\nlevel-type=minecraft:normal\n"
        "online-mode=false\nview-distance=4\nsimulation-distance=4\nspawn-chunk-radius=0\n",
        encoding="ascii")
    init = run / "isolated.init.gradle"
    init.write_text(
        "allprojects { afterEvaluate { neoForge.runs.named('server') {\n"
        "    gameDirectory = new File(System.getenv('CANYON_TEST_DIRECTORY'))\n"
        "} } }\n", encoding="ascii")
    wrapper = str(project / ("gradlew.bat" if os.name == "nt" else "gradlew"))
    args = [wrapper, "--no-configuration-cache", "-I", str(init), "runServer"]
    if os.name != "nt" and not os.access(wrapper, os.X_OK):
        args.insert(0, "sh")
    if os.getenv("CANYON_OFFLINE") == "1":
        args.insert(-1, "--offline")
    env = dict(os.environ, CANYON_TEST_DIRECTORY=str(run))
    flags = subprocess.CREATE_NEW_PROCESS_GROUP if os.name == "nt" else 0
    with (run / "server-console.log").open("wb") as console:
        process = subprocess.Popen(args, cwd=project, env=env, stdout=console,
                                   stderr=subprocess.STDOUT, creationflags=flags,
                                   start_new_session=os.name != "nt")
        def command(value, log=True):
            response = rcon(port, password, value)
            if log:
                with (run / "commands.log").open("a", encoding="utf-8") as stream:
                    stream.write(f"> {value}\n{response}\n")
            return response

        try:
            deadline = time.monotonic() + 240
            while time.monotonic() < deadline:
                if process.poll() is not None:
                    raise RuntimeError("服务端在启动阶段退出")
                try:
                    rcon(port, password, "list", timeout=2)
                    break
                except (OSError, struct.error):
                    time.sleep(1)
            else:
                raise TimeoutError("服务端启动超时")
            for ox, oz in [(0, 0), (12000, 0), (-12000, 0), (0, 12000), (0, -12000)]:
                result = command(f"execute positioned {ox} 100 {oz} run locate biome {BIOME}")
                match = re.search(r"\[(-?\d+),\s*(-?\d+),\s*(-?\d+)\]", result)
                if match:
                    break
            else:
                raise RuntimeError(f"无法定位群系：{result}")
            located = tuple(map(int, match.groups()))
            lx, _, lz = located
            print(f"{seed}: {located}", flush=True)
            boxes = list(survey_boxes(located, seed)) if survey else [
                (lx - 48, lz - 48, lx + 48, lz + 48),
                (-5248, -4592, -5008, -4400), (-5008, -4592, -4928, -4400)]
            if first_batch:
                boxes = boxes[:1]
            if reverse:
                boxes.reverse()
            start = time.monotonic()
            retries = 0
            for box in boxes:
                retries += wait_for_box(command, box)
                if survey:
                    command("forceload remove " + " ".join(map(str, box)))
            elapsed = time.monotonic() - start
            (run / "sample.json").write_text(json.dumps(
                {"seed": seed, "located": located, "boxes": boxes,
                 "seconds": elapsed, "retries": retries}), encoding="utf-8")
            command("save-all flush")
            command("stop")
            if process.wait(timeout=60) != 0:
                raise RuntimeError("服务端异常退出，请查看 server-console.log")
            return located
        finally:
            if process.poll() is None:
                try:
                    command("stop")
                    process.wait(timeout=60)
                except (OSError, RuntimeError, struct.error, subprocess.TimeoutExpired):
                    if os.name == "nt":
                        subprocess.run(["taskkill", "/PID", str(process.pid), "/T", "/F"],
                                       stdout=console, stderr=subprocess.STDOUT, check=False)
                    else:
                        os.killpg(process.pid, signal.SIGKILL)
                    process.wait(timeout=15)


def route(world, center, z0, side, floor, levels):
    """从高处沿实际落脚面搜索，状态记录已依序走过的岩台数。"""
    previous = {}
    queue = deque()
    for x in (center + side * r for r in range(13, 19)):
        for z in range(z0 - 23, z0 - 13):
            for y in range(floor + 20, floor + 25):
                if world.stands(x, y, z):
                    state = (x, y, z, 0)
                    previous[state] = None
                    queue.append(state)
    while queue:
        state = queue.popleft()
        x, y, z, progress = state
        if progress == 3 and y == floor and abs(x - center) <= 5 and world.biome(x, y + 1, z) == BIOME:
            result = []
            while state is not None:
                result.append(state)
                state = previous[state]
            return result[::-1]
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            nx, nz = x + dx, z + dz
            if not 0 <= (nx - center) * side <= 23 or abs(nz - z0) > 23:
                continue
            for ny in (y, y - 1):
                if ny < floor or not world.stands(nx, ny, nz):
                    continue
                visited = progress
                if progress < 3 and (nx, ny, nz) in levels[2 - progress]:
                    visited += 1
                neighbor = nx, ny, nz, visited
                if neighbor not in previous:
                    previous[neighbor] = state
                    queue.append(neighbor)
    return None


def standing_decks(world, center, z0, side, floor):
    """按落脚面和三格净空提取三层岩台，单点验收与批量检测共用。"""
    return [{(x, y, z) for r in range(6, 16)
             for x in (center + side * r,)
             for z in range(z0 - 18, z0 + 15)
             if world.stands(x, y, z) and world.block(x, y, z).endswith("terracotta")}
            for y in (floor + 5, floor + 10, floor + 15)]


def inspect(world, located):
    floor = 68
    offset = SEED % 80
    lx, _, lz = located
    areas = [(lx - 40, lx + 40, lz - 48, lz + 48), (-5232, -4944, -4576, -4416)]
    candidates = []
    for xmin, xmax, zmin, zmax in areas:
        for center in range(xmin, xmax + 1):
            if (center + offset) % 80:
                continue
            for side in (1, -1):
                for z0 in range(zmin, zmax + 1):
                    if (z0 + offset + (10 if side < 0 else 0)) % 48:
                        continue
                    levels = standing_decks(world, center, z0, side, floor)
                    spans = [sorted({z for x, _, z in cells if abs(x - center) == 12
                                     and z <= z0 + 6 + level * 3})
                             for level, cells in enumerate(levels)]
                    overlaps = [
                        sorted((x, y, z) for x, y, z in levels[level]
                               if (x, y + 5, z) in levels[level + 1])
                        for level in (0, 1)
                    ]
                    candidates.append({"谷线": (center, z0), "岸侧": side,
                                       "每层纵向长度": [len(span) for span in spans],
                                       "重叠数": list(map(len, overlaps))})
                    if any(len(span) < 12 for span in spans) or not all(overlaps):
                        continue
                    if not all(3 <= spans[i + 1][0] - spans[i][0] <= 8 for i in (0, 1)):
                        continue
                    path = route(world, center, z0, side, floor, levels)
                    if not path or len({(x // 16, z // 16) for x, _, z, _ in path}) < 2:
                        continue
                    x, _, z = overlaps[0][len(overlaps[0]) // 2]
                    section = {y: "".join("." if world.block(xx, y, z) in AIR else "#"
                                          for xx in range(center - 19, center + 20))
                               for y in range(floor + 25, floor - 1, -1)}
                    return {"种子": SEED, "定位": located, "谷线": (center, z0), "岸侧": side,
                            "每层纵向长度": list(map(len, spans)),
                            "岩台": [path[next(i for i, p in enumerate(path) if p[3] == step)][:3]
                                     for step in (1, 2, 3)],
                            "相邻层重叠样本": [pair[len(pair) // 2] for pair in overlaps],
                            "截面 Z": z, "截面起点 X": center - 19, "截面": section,
                            "路线（脚下方块坐标及已通过层数）": path,
                            "最大单步落差": max(a[1] - b[1] for a, b in zip(path, path[1:]))}
    raise RuntimeError("没有找到满足叠盖与通行条件的地段\n" + json.dumps(candidates, ensure_ascii=False))


def main():
    base = ROOT / "build" / "comment-canyon-test"
    base.mkdir(parents=True, exist_ok=True)
    run = Path(tempfile.mkdtemp(prefix="world-", dir=base))
    print(run, flush=True)
    try:
        result = inspect(World(run / "canyon" / "region"), generate(run))
        result["结果"] = "通过"
    except Exception as error:
        result = {"结果": "失败", "原因": str(error)}
        raise
    finally:
        (run / "report.json").write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")


if __name__ == "__main__":
    main()
