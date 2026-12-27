"""makes the kaykit character files phone sized.

usage: strip_glb.py <kaykit folder> <output folder>

every kaykit character carries the same 76-95 animations and its own texture. this keeps the
bodies without animations, textures and weapons, and writes one shared animation file per rig.
"""
import glob, json, os, struct, sys

HUMAN = """Idle Unarmed_Idle Walking_A Walking_C Running_A Running_B Cheer Interact PickUp Throw
Use_Item Jump_Full_Short Jump_Full_Long Hit_A Hit_B Death_A Lie_Down Lie_Idle Lie_StandUp
Sit_Floor_Down Sit_Floor_Idle Sit_Chair_Idle Spellcast_Raise Spellcasting Block Blocking
Dodge_Backward Walking_Backwards 1H_Melee_Attack_Chop Unarmed_Melee_Attack_Punch_A""".split()
SKELETON = HUMAN + "Taunt Skeletons_Awaken_Floor Walking_D_Skeletons".split()
BODY = ("Body", "Head", "Arm", "Leg", "Cape", "Cloak", "Hat", "Helmet", "Hood", "Eyes", "Jaw", "Skull")
SIZE = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4, "MAT4": 16}
WIDTH = {5120: 1, 5121: 1, 5122: 2, 5123: 2, 5125: 4, 5126: 4}


def load(path):
    raw = open(path, "rb").read()
    n = struct.unpack("<I", raw[12:16])[0]
    return json.loads(raw[20:20 + n]), raw[28 + n:]


def accessor_bytes(doc, blob, index):
    acc = doc["accessors"][index]
    view = doc["bufferViews"][acc["bufferView"]]
    item = SIZE[acc["type"]] * WIDTH[acc["componentType"]]
    stride = view.get("byteStride", item)
    start = view.get("byteOffset", 0) + acc.get("byteOffset", 0)
    if stride == item:
        return blob[start:start + item * acc["count"]]
    return b"".join(blob[start + i * stride:start + i * stride + item] for i in range(acc["count"]))


def save(path, doc, blob, keep_mesh, keep_anims):
    doc = json.loads(json.dumps(doc))
    used = {}
    out = bytearray()
    accessors, views = [], []

    def take(i):
        if i in used:
            return used[i]
        data = accessor_bytes(doc, blob, i)
        while len(out) % 4:
            out.append(0)
        views.append({"buffer": 0, "byteOffset": len(out), "byteLength": len(data)})
        out.extend(data)
        acc = dict(doc["accessors"][i], bufferView=len(views) - 1)
        acc.pop("byteOffset", None)
        accessors.append(acc)
        used[i] = len(accessors) - 1
        return used[i]

    meshes = []
    for node in doc["nodes"]:
        if "mesh" not in node:
            continue
        if not keep_mesh(node["name"]):
            del node["mesh"]
            node.pop("skin", None)
            continue
        mesh = doc["meshes"][node["mesh"]]
        for prim in mesh["primitives"]:
            prim["attributes"] = {k: take(v) for k, v in prim["attributes"].items()
                                  if k in ("POSITION", "NORMAL", "TEXCOORD_0", "JOINTS_0", "WEIGHTS_0")}
            if "indices" in prim:
                prim["indices"] = take(prim["indices"])
            prim.pop("targets", None)
            prim["material"] = 0
        meshes.append(mesh)
        node["mesh"] = len(meshes) - 1
    for skin in doc["skins"]:
        skin["inverseBindMatrices"] = take(skin["inverseBindMatrices"])
    anims = [a for a in doc.get("animations", []) if a["name"] in keep_anims]
    for anim in anims:
        for s in anim["samplers"]:
            s["input"], s["output"] = take(s["input"]), take(s["output"])
    doc["meshes"], doc["animations"] = meshes, anims
    doc["materials"] = [{"name": "body"}]
    for key in ("images", "textures", "samplers"):
        doc.pop(key, None)
    for key in ("meshes", "animations"):
        if not doc[key]:
            del doc[key]
    if "meshes" not in doc:
        # godot only builds a skeleton for a skin that some mesh uses
        raise SystemExit("no meshes kept in " + path)
    doc["accessors"], doc["bufferViews"] = accessors, views
    while len(out) % 4:
        out.append(0)
    doc["buffers"] = [{"byteLength": len(out)}]
    head = json.dumps(doc, separators=(",", ":")).encode()
    head += b" " * (-len(head) % 4)
    with open(path, "wb") as f:
        f.write(struct.pack("<4sII", b"glTF", 2, 28 + len(head) + len(out)))
        f.write(struct.pack("<I4s", len(head), b"JSON") + head)
        f.write(struct.pack("<I4s", len(out), b"BIN\0") + bytes(out))
    print(os.path.basename(path), os.path.getsize(path) // 1024, "kb", len(anims), "animations")


def main(src, dst):
    for path in sorted(glob.glob(src + "/*/addons/*/Characters/gltf/*.glb")):
        doc, blob = load(path)
        name = os.path.basename(path)[:-4].lower()
        is_body = lambda n: any(b in n for b in BODY)
        save(f"{dst}/{name}.glb", doc, blob, is_body, ())
        if name == "knight":
            save(f"{dst}/anims_human.glb", doc, blob, lambda n: n.endswith("_Head"), HUMAN)
        if name == "skeleton_minion":
            save(f"{dst}/anims_skeleton.glb", doc, blob, lambda n: n.endswith("_Jaw"), SKELETON)


main(sys.argv[1], sys.argv[2])
