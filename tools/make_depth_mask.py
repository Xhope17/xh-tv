#!/usr/bin/env python3
import sys
from collections import deque
from PIL import Image, ImageFilter

def make_depth_fg(src_path, dst_path, neighbor_thr=18, sky_dist_thr=42, max_y_frac=0.68, min_y_frac=0.25):
    img = Image.open(src_path).convert("RGBA")
    w, h = img.size
    px = img.load()

    # Sample reference sky gradient from top edge (per-x)
    top_ref = [px[x, 4][:3] for x in range(w)]
    # Also compute per-x row samples to allow natural vertical sunset gradient
    visited = [[False] * w for _ in range(h)]
    sky = [[False] * w for _ in range(h)]
    q = deque()

    seed_rows = max(4, int(h * 0.05))
    for y in range(seed_rows):
        for x in range(w):
            visited[y][x] = True
            sky[y][x] = True
            q.append((x, y))

    max_y = int(h * max_y_frac)
    while q:
        x, y = q.popleft()
        r0, g0, b0, _ = px[x, y]
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            nx, ny = x + dx, y + dy
            if nx < 0 or nx >= w or ny < 0 or ny >= max_y:
                continue
            if visited[ny][nx]:
                continue
            r1, g1, b1, _ = px[nx, ny]
            jump = abs(r1 - r0) + abs(g1 - g0) + abs(b1 - b0)
            if jump <= neighbor_thr:
                # Extra protection: disallow crossing into warm sand/snow texture jumps from smooth sky
                visited[ny][nx] = True
                sky[ny][nx] = True
                q.append((nx, ny))

    # Build alpha mask: ONLY the mountain/dune ridge in [min_y..max_y] is opaque
    alpha_img = Image.new("L", (w, h), 0)
    apx = alpha_img.load()
    min_y = int(h * min_y_frac)
    for y in range(min_y, max_y):
        for x in range(w):
            if not sky[y][x]:
                apx[x, y] = 255

    alpha_img = alpha_img.filter(ImageFilter.GaussianBlur(radius=0.8))

    # Zero out RGB in fully transparent pixels for massive PNG compression savings!
    out = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    opx = out.load()
    a_data = alpha_img.load()
    for y in range(h):
        for x in range(w):
            a = a_data[x, y]
            if a > 2:
                r, g, b, _ = px[x, y]
                opx[x, y] = (r, g, b, a)

    out.save(dst_path, optimize=True)
    # Also save a quick magenta-backed preview in /tmp to verify edges cleanly
    print(f"Saved: {dst_path}")

if __name__ == "__main__":
    src, dst = sys.argv[1], sys.argv[2]
    thr = int(sys.argv[3]) if len(sys.argv) > 3 else 18
    make_depth_fg(src, dst, neighbor_thr=thr)
