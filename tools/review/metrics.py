"""Numbers for the visual review: how alike tool outlines are at 16 px, and how long each tool and its grip are in hand."""
import os, sys, itertools
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from r3d import *
from sheets import TOOLS, item_def

def layers(t):
    model = load_model(item_def("forged_" + t)[0])
    h = texture(model["textures"]["layer0"])[:, :, 3] > 25
    m = texture(model["textures"]["layer1"])[:, :, 3] > 25
    sc = model["display"].get("thirdperson_righthand", {}).get("scale", [1])[0]
    return h, m, sc

if __name__ == "__main__":
    masks = {t: (lambda h, m, s: h | m)(*layers(t)) for t in TOOLS}
    print("Most alike outlines (share of pixels in common, 1.00 = identical):")
    pairs = sorted(((masks[a] & masks[b]).sum() / (masks[a] | masks[b]).sum(), a, b) for a, b in itertools.combinations(TOOLS, 2))[::-1]
    for iou, a, b in pairs[:12]:
        print("  %.2f  %s / %s" % (iou, a, b))
    print("\nIn hand (third person), in blocks; the player is 1.8 tall and a fist is 0.25 wide:")
    print("  %-18s %5s %6s %6s %6s" % ("tool", "scale", "length", "grip", "grip%"))
    for t in TOOLS:
        h, m, sc = layers(t)
        ys, xs = np.nonzero(h | m); tt = (xs + (15 - ys)) / 2
        gy, gx = np.nonzero(h & ~m); gt = (gx + (15 - gy)) / 2
        k = math.sqrt(2) / 16 * sc
        L = (tt.max() - tt.min() + 1) * k; G = (gt.max() - gt.min() + 1) * k if len(gt) else 0
        print("  %-18s %5.2f %6.2f %6.2f %5.0f%%" % (t, sc, L, G, 100 * G / L))
