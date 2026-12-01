#!/usr/bin/env python3
"""Protocol-level 26.3 client probe against the local Paper smoke server.

This uses ProtoBot as a real offline-mode Minecraft protocol client. It
acknowledges the required pack only after fetching its URL and checking SHA-1,
then sends /uhc config as an operator, toggles CutClean through the same
server-side action command used by buttons, and verifies the server emits
native show_dialog packets. The smoke harness also checks that CutClean was
persisted to settings.yml. It does not render a GUI or assert that a human
sees/clicks the dialog.
"""

from __future__ import annotations

import asyncio
import hashlib
import sys
import urllib.request
from urllib.parse import urlparse

from protobot import Bot
from protobot.protocol.codec import PacketReader, PacketWriter

# Verified against PommeMC's protocol-26.3.json (native protocol 777).
PLAY_CLIENTBOUND_RESOURCE_PACK_PUSH = 0x52
PLAY_SERVERBOUND_RESOURCE_PACK = 0x32
PLAY_CLIENTBOUND_SHOW_DIALOG = 0x8F


def pack_status_payload(pack_id: bytes, action: int) -> bytes:
    return pack_id + PacketWriter().write_varint(action).to_bytes()


def download_pack(url: str, expected_sha1: str) -> int:
    parsed = urlparse(url)
    if parsed.scheme != "http" or parsed.hostname not in {"127.0.0.1", "localhost"}:
        # The smoke server's public URL may use the runner's private interface
        # address. Keep the same port/path but route to the local test server.
        if parsed.scheme != "http" or not parsed.port:
            raise RuntimeError(f"Unexpected pack URL in isolated smoke test: {url}")
        url = f"http://127.0.0.1:{parsed.port}{parsed.path}"
    request = urllib.request.Request(url, headers={"User-Agent": "UhcCore-ProtoProbe/1.0"})
    with urllib.request.urlopen(request, timeout=15) as response:
        body = response.read()
        if response.status != 200 or response.headers.get("Content-Type") != "application/zip":
            raise RuntimeError(f"Pack GET returned unexpected HTTP response: {response.status}")
    digest = hashlib.sha1(body).hexdigest()
    if digest != expected_sha1:
        raise RuntimeError(f"Downloaded pack SHA-1 mismatch: {digest} != {expected_sha1}")
    return len(body)


async def run(host: str, port: int) -> None:
    bot = Bot(host, port=port, username="UhcProbe", version="26.3", resolve_srv=False)
    pack_done = asyncio.get_running_loop().create_future()
    dialogs_seen: asyncio.Queue[object] = asyncio.Queue()

    async def on_pack_push(packet) -> None:
        if pack_done.done():
            return
        payload = PacketReader(packet.payload)
        pack_id = payload.read_raw(16)
        url = payload.read_string()
        expected_sha1 = payload.read_string(max_chars=40)
        required = payload.read_bool()
        has_prompt = payload.read_bool()
        if has_prompt:
            # The native dialog NBT is not needed for this pack-transfer probe.
            payload.read_remaining()
        if payload.remaining:
            raise RuntimeError("Trailing bytes in resource_pack_push")
        if not required:
            raise RuntimeError("Expected UhcCore's resource pack to be mandatory")
        await bot.send_raw(
            PLAY_SERVERBOUND_RESOURCE_PACK,
            pack_status_payload(pack_id, 3),  # ACCEPTED
        )
        size = await asyncio.to_thread(download_pack, url, expected_sha1)
        await bot.send_raw(
            PLAY_SERVERBOUND_RESOURCE_PACK,
            pack_status_payload(pack_id, 4),  # DOWNLOADED
        )
        await bot.send_raw(
            PLAY_SERVERBOUND_RESOURCE_PACK,
            pack_status_payload(pack_id, 0),  # SUCCESSFULLY_LOADED
        )
        pack_done.set_result((url, size, expected_sha1))

    def on_show_dialog(packet) -> None:
        dialogs_seen.put_nowait(packet)

    bot.on(f"packet:play:{PLAY_CLIENTBOUND_RESOURCE_PACK_PUSH}", on_pack_push)
    bot.on(f"packet:play:{PLAY_CLIENTBOUND_SHOW_DIALOG}", on_show_dialog)

    try:
        await bot.start()
        await bot.wait_ready(timeout=45)
        await bot.wait_loaded(timeout=45)
        url, size, digest = await asyncio.wait_for(pack_done, timeout=30)
        print(f"CLIENT_LOGIN_OK version=26.3 username={bot.username}", flush=True)
        print(f"CLIENT_PACK_OK bytes={size} sha1={digest} url={url}", flush=True)
        await bot.send_command("/uhc config")
        await asyncio.wait_for(dialogs_seen.get(), timeout=20)
        print("CLIENT_CONFIG_COMMAND_OK dialog=play:0x8f permission=admin", flush=True)
        await bot.send_command("/uhc dialog scenario:cutclean")
        await asyncio.wait_for(dialogs_seen.get(), timeout=20)
        print("CLIENT_CONFIG_ACTION_OK action=scenario:cutclean", flush=True)
        await bot.send_command("/uhc info")
        await asyncio.wait_for(dialogs_seen.get(), timeout=20)
        print("CLIENT_INFO_COMMAND_OK dialog=play:0x8f", flush=True)
    finally:
        await bot.close()


def main() -> None:
    if len(sys.argv) != 3:
        raise SystemExit("Usage: probe_paper_client.py HOST PORT")
    asyncio.run(run(sys.argv[1], int(sys.argv[2])))


if __name__ == "__main__":
    main()
