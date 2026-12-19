"""运行评论区峡谷服务端验收。需要 Python 3.10+、nbtlib 2.0.4、NumPy 和 JDK 21。"""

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


def survey_boxes(located):
    """对齐区块，4 批覆盖 512×512。"""
    x, _, z = located
    left, top = (x // 16 - 16) * 16, (z // 16 - 16) * 16
    for dx in range(0, 512, 256):
        for dz in range(0, 512, 256):
            yield left + dx, top + dz, left + dx + 255, top + dz + 255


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


def generate(run, seed=SEED, reverse=False, project=None, first_batch=False, sample_box=None):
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
            print(f"{seed}: {located}", flush=True)
            boxes = [sample_box] if sample_box else list(survey_boxes(located))
            if first_batch:
                boxes = boxes[:1]
            if reverse:
                if len(boxes) == 1:
                    x, z, right, bottom = boxes[0]
                    boxes = [(x, z, x + 127, bottom), (x + 128, z, right, bottom)]
                boxes.reverse()
            start = time.monotonic()
            retries = 0
            for box in boxes:
                retries += wait_for_box(command, box)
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


def main():
    from inspect_comment_canyon import analyse

    base = ROOT / "build" / "comment-canyon-test"
    base.mkdir(parents=True, exist_ok=True)
    run = Path(tempfile.mkdtemp(prefix="world-", dir=base))
    print(run, flush=True)
    try:
        generate(run, first_batch=True)
        result = analyse(run)
        if not result["reference"]:
            raise RuntimeError("深峡谷、跨区块步道或回声岩组未通过验收，详见 surface.json 和 routes.json")
        result["结果"] = "通过"
    except Exception as error:
        result = {"结果": "失败", "原因": str(error)}
        raise
    finally:
        (run / "report.json").write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")


if __name__ == "__main__":
    main()
