"""Small, non-resetting WDA client for authorized openVideo device checks.

Uses an existing WebDriverAgent session; never creates/deletes a session or app data.
Call `state` between actions and use only observed identifiers/coordinates.
"""
import argparse
import base64
import json
from datetime import datetime, timezone
from pathlib import Path
import urllib.request
import xml.etree.ElementTree as ET

parser = argparse.ArgumentParser()
parser.add_argument("action", choices=["state", "tap", "drag", "value", "launch", "terminate"])
parser.add_argument("arguments", nargs="*")
parser.add_argument("--url", default="http://127.0.0.1:8137")
parser.add_argument("--out", default="parity-evidence/physical-2026-10-16")
parser.add_argument("--reveal", action="store_true", help="Explicitly drag the owning scroll view before a visible tap")
parser.add_argument("--store", help="Existing isolated openVideo test store")
parser.add_argument("--restore", action="store_true")
args = parser.parse_args()


def request(path, data=None, session=True):
    url = args.url + (f"/session/{session_id}" if session else "") + path
    payload = None if data is None else json.dumps(data).encode()
    req = urllib.request.Request(url, payload, {"Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=60) as response:
        result = json.load(response)
    value = result.get("value")
    if isinstance(value, dict) and value.get("error"):
        raise RuntimeError(value)
    return value


with urllib.request.urlopen(args.url + "/status", timeout=10) as response:
    session_id = json.load(response)["sessionId"]


def element(identifier):
    found = request("/element", {"using": "accessibility id", "value": identifier})
    return found.get("element-6066-11e4-a52e-4f735466cecf") or found["ELEMENT"]


def visible_rect(identifier):
    for attempt in range(16):
        root = ET.fromstring(request("/source"))
        parents = {child: parent for parent in root.iter() for child in parent}
        node = next((n for n in root.iter() if n.get("name") == identifier and
                     n.tag.endswith(("Button", "TextField", "Slider"))), None)
        container = None
        if node is not None:
            parent = parents.get(node)
            while parent is not None:
                if parent.tag.endswith("ScrollView"):
                    container = parent
                    break
                parent = parents.get(parent)
        if container is None and node is None:
            container = next((n for n in root.iter() if n.get("name") == "editor_controls"), None)
        def rect(n):
            return {k: float(n.get(k, 0)) for k in ("x", "y", "width", "height")}
        window = rect(root)
        bounds = rect(container) if container is not None else window
        bounds["width"] = min(bounds["width"], window["width"] - bounds["x"])
        bounds["height"] = min(bounds["height"], window["height"] - bounds["y"])
        frame = rect(node) if node is not None else None
        if frame and node.get("visible") == "true" and all((
            frame["x"] >= bounds["x"], frame["y"] >= bounds["y"],
            frame["x"] + frame["width"] <= bounds["x"] + bounds["width"] + 1,
            frame["y"] + frame["height"] <= bounds["y"] + bounds["height"] + 1,
        )):
            assert node.get("enabled") == "true", "Control is disabled"
            return frame
        assert args.reveal and container is not None, f"Control clipped/off-screen: {identifier}: {frame}"
        cx = bounds["x"] + bounds["width"] / 2
        cy = bounds["y"] + bounds["height"] / 2
        if container.get("name") == "quick_actions":
            delta = bounds["width"] * 0.25 * (1 if frame["x"] < cx else -1)
            start = (cx - delta / 2, cy)
            end = (cx + delta / 2, cy)
        else:
            delta = bounds["height"] * 0.3 * (1 if frame and frame["y"] < cy else -1)
            start = (cx, cy - delta / 2)
            end = (cx, cy + delta / 2)
        request("/wda/dragfromtoforduration", {"fromX": start[0], "fromY": start[1],
                                               "toX": end[0], "toY": end[1], "duration": 0.4})
    raise AssertionError(f"Could not reveal {identifier}")


if args.action == "state":
    name = args.arguments[0]
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    source = request("/source")
    (out / f"{name}.xml").write_text(source)
    (out / f"{name}.png").write_bytes(base64.b64decode(request("/screenshot")))
    root = ET.fromstring(source)
    print("APP", root.attrib.get("bundleId"), root.attrib.get("label"))
    for node in root.iter():
        a = node.attrib
        if node.tag.endswith("StaticText") and not a.get("name", "").startswith(("tracking_", "filter_", "processing_")):
            continue
        if a.get("visible") == "true" and node.tag.endswith(("Button", "TextField", "Slider", "StaticText", "ScrollView")):
            print(json.dumps({k: a[k] for k in ("type", "name", "label", "value", "enabled", "x", "y", "width", "height") if k in a}, ensure_ascii=False))
elif args.action == "tap":
    rect = visible_rect(args.arguments[0])
    window = request("/window/size")
    assert 0 <= rect["x"] and 0 <= rect["y"]
    assert rect["x"] + rect["width"] <= window["width"] + 1
    assert rect["y"] + rect["height"] <= window["height"] + 1
    assert rect["width"] > 0 and rect["height"] > 0
    point = {"x": rect["x"] + rect["width"] / 2, "y": rect["y"] + rect["height"] / 2}
    print("VISIBLE TAP", args.arguments[0], rect, point)
    request("/wda/tap", point)
elif args.action == "drag":
    x1, y1, x2, y2 = map(float, args.arguments)
    request("/wda/dragfromtoforduration", {"fromX": x1, "fromY": y1, "toX": x2, "toY": y2, "duration": 0.4})
elif args.action == "value":
    uid = element(args.arguments[0])
    request(f"/element/{uid}/value", {"value": args.arguments[1]})
elif args.action == "launch":
    bundle = args.arguments[0] if args.arguments else "com.openvideo.ios"
    environment = {"OPENVIDEO_UI_TEST": "1"} if bundle == "com.openvideo.ios" else {}
    if args.store:
        assert bundle == "com.openvideo.ios" and args.store.startswith("openVideoUITests-"), "Use an isolated openVideo store"
        environment["OPENVIDEO_UI_TEST_STORE"] = args.store
    if args.restore:
        environment["OPENVIDEO_UI_TEST_RESTORE"] = "1"
    request("/wda/apps/launch", {"bundleId": bundle, "environment": environment, "shouldWaitForQuiescence": False})
elif args.action == "terminate":
    request("/wda/apps/terminate", {"bundleId": "com.openvideo.ios"})

out = Path(args.out)
out.mkdir(parents=True, exist_ok=True)
with (out / "operations.jsonl").open("a") as log:
    log.write(json.dumps({"time": datetime.now(timezone.utc).isoformat(), "action": args.action,
                          "arguments": args.arguments, "session": session_id}, ensure_ascii=False) + "\n")
