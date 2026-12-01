"""Analysis for 'BLE Advertiser Detection' (CS4473 Option A).
Usage: python analysis.py <folder with BLE_*.csv> <output folder>
Produces summary tables (CSV + LaTeX snippets) and figures (PDF)."""
import sys, glob, os
import numpy as np, pandas as pd
import matplotlib; matplotlib.use("Agg")
import matplotlib.pyplot as plt

DATA, OUT = sys.argv[1], sys.argv[2]
os.makedirs(OUT, exist_ok=True)
KNOWN = "TEST01"
FIXED_WINDOWS = [5, 10, 30, 60]          # s, from scan start (proposal)
SLIDE_WINDOWS = [1, 2, 3, 5, 10]         # s, sliding windows
STEP_MS = 100
MODES = ["LOW_LATENCY", "LOW_POWER"]
COL = {"LOW_LATENCY": "#257de0", "LOW_POWER": "#f47230"}
MRK = {"LOW_LATENCY": "o", "LOW_POWER": "s"}
LBL = {"LOW_LATENCY": "Low latency", "LOW_POWER": "Low power"}

d = pd.concat([pd.read_csv(f) for f in sorted(glob.glob(os.path.join(DATA, "*.csv")))])
adv = d[d.record_type == "ADVERTISEMENT"]
# RSSI 127 = "unavailable" on Android; keep the record (device was heard) but drop it from RSSI statistics
adv = adv.assign(rssi_dbm=adv.rssi_dbm.where(adv.rssi_dbm.between(-127, -1)))

rows, slide_rows, gaps = [], [], []
for (sid, m, dist, tr), a in adv.groupby(["session_id", "scan_mode", "distance_m", "trial"]):
    k = a[a.test_id == KNOWN].sort_values("timestamp_ms")
    ts = k.timestamp_ms.to_numpy()
    r = dict(session=sid, mode=m, dist=dist, trial=tr,
             hits=len(k), ttfd_s=ts.min() / 1000 if len(ts) else np.nan,
             rssi=k.rssi_dbm.mean(), rssi_sd=k.rssi_dbm.std(),
             known_ids=k.device_id.nunique(),
             bg_ids=a[a.test_id != KNOWN].device_id.nunique(),
             max_gap_s=np.diff(ts).max() / 1000 if len(ts) > 1 else np.nan)
    for w in FIXED_WINDOWS:
        aw = a[a.timestamp_ms <= w * 1000]
        r[f"det{w}"] = int((aw.test_id == KNOWN).any())
        r[f"ids{w}"] = aw.device_id.nunique()
        r[f"kerr{w}"] = abs(aw[aw.test_id == KNOWN].test_id.nunique() - 1)
    rows.append(r)
    g = np.diff(ts); gaps += [(m, x) for x in g]
    sr = dict(mode=m, dist=dist, trial=tr)
    for w in SLIDE_WINDOWS:
        starts = np.arange(0, 60000 - w * 1000 + 1, STEP_MS)
        sr[f"p{w}"] = np.mean([((ts >= s) & (ts < s + w * 1000)).any() for s in starts])
    slide_rows.append(sr)

S = pd.DataFrame(rows).sort_values(["mode", "dist", "trial"])
W = pd.DataFrame(slide_rows).sort_values(["mode", "dist", "trial"])
S.to_csv(f"{OUT}/per_session.csv", index=False)
W.to_csv(f"{OUT}/sliding_window_per_session.csv", index=False)
G = pd.DataFrame(gaps, columns=["mode", "gap_ms"])
print(G.groupby("mode").gap_ms.describe().round(0))

agg = S.groupby(["mode", "dist"]).agg(
    hits_m=("hits", "mean"), hits_s=("hits", "std"),
    ttfd_m=("ttfd_s", "mean"), ttfd_s=("ttfd_s", "std"),
    rssi_m=("rssi", "mean"), rssi_s=("rssi", "std"),
    det5=("det5", "sum"), det10=("det10", "sum"), det30=("det30", "sum"), det60=("det60", "sum"),
    ids5_m=("ids5", "mean"), ids60_m=("ids60", "mean"), ids60_s=("ids60", "std"),
    kerr60=("kerr60", "mean")).reset_index()
agg.to_csv(f"{OUT}/summary.csv", index=False)
WA = W.groupby(["mode", "dist"]).agg(["mean", "std"]).drop(columns="trial")
WA.to_csv(f"{OUT}/sliding_window_summary.csv")
print(agg.round(2).to_string()); print(WA.round(2).to_string())

# path-loss fit RSSI = A - 10 n log10(d), all sessions
x = -10 * np.log10(S.dist.astype(float)); n, A = np.polyfit(x, S.rssi, 1)
print(f"path loss: A={A:.1f} dBm at 1 m, n={n:.2f}")

# ---- LaTeX tables
short = {"LOW_LATENCY": "LL", "LOW_POWER": "LP"}
with open(f"{OUT}/table_summary.tex", "w") as f:
    for _, r in agg.iterrows():
        f.write(f"{short[r['mode']]} & {r.dist} & {r.hits_m:.1f}$\\pm${r.hits_s:.1f} & "
                f"{r.ttfd_m:.2f}$\\pm${r.ttfd_s:.2f} & {r.rssi_m:.1f}$\\pm${r.rssi_s:.1f} & "
                f"{int(r.det5)}/3 & {int(r.det10)}/3 & {r.ids60_m:.1f}$\\pm${r.ids60_s:.1f} \\\\\n")
with open(f"{OUT}/table_sliding.tex", "w") as f:
    for (m, dist), r in WA.iterrows():
        cells = " & ".join(f"{r[(f'p{w}', 'mean')]:.2f}" for w in SLIDE_WINDOWS)
        f.write(f"{short[m]} & {dist} & {cells} \\\\\n")
with open(f"{OUT}/table_hits.tex", "w") as f:
    for _, r in S.pivot_table(index=["mode", "dist"], columns="trial", values="hits").iterrows():
        pass
    P = S.pivot_table(index=["mode", "dist"], columns="trial", values="ttfd_s")
    H = S.pivot_table(index=["mode", "dist"], columns="trial", values="hits")
    for idx in H.index:
        f.write(f"{short[idx[0]]} & {idx[1]} & " + " & ".join(str(int(v)) for v in H.loc[idx]) + " & "
                + " & ".join(f"{v:.2f}" for v in P.loc[idx]) + " \\\\\n")

# ---- Figures
plt.rcParams.update({"font.size": 8, "font.family": "serif", "axes.spines.top": False,
                     "axes.spines.right": False, "axes.edgecolor": "#666666",
                     "axes.labelcolor": "#191919", "xtick.color": "#666666", "ytick.color": "#666666",
                     "axes.grid": True, "grid.color": "#e6e6e6", "grid.linewidth": 0.6})

# Fig 2: sliding-window detection probability, one panel per distance
fig, axs = plt.subplots(1, 3, figsize=(7.0, 2.1), sharey=True)
for ax, dist in zip(axs, [1, 5, 10]):
    for m in MODES:
        mu = [WA.loc[(m, dist), (f"p{w}", "mean")] for w in SLIDE_WINDOWS]
        sd = [WA.loc[(m, dist), (f"p{w}", "std")] for w in SLIDE_WINDOWS]
        ax.errorbar(SLIDE_WINDOWS, mu, yerr=sd, color=COL[m], marker=MRK[m], ms=4, lw=1.5,
                    capsize=2, label=LBL[m], ls="-" if m == "LOW_LATENCY" else "--")
    ax.set_title(f"{dist} m", fontsize=8, color="#191919")
    ax.set_xticks(SLIDE_WINDOWS); ax.set_xlabel("Observation window (s)")
    ax.set_ylim(0, 1.05)
axs[0].set_ylabel("P(known advertiser detected)")
axs[0].legend(frameon=False, loc="lower right")
fig.tight_layout(); fig.savefig(f"{OUT}/fig_window.pdf"); plt.close(fig)

# Fig 3: RSSI vs distance, trial means as points + condition mean
fig, ax = plt.subplots(figsize=(3.3, 2.1))
for i, m in enumerate(MODES):
    s = S[S["mode"] == m]; off = -0.15 if i == 0 else 0.15
    ax.scatter(s.dist + off, s.rssi, color=COL[m], marker=MRK[m], s=12, alpha=0.45, lw=0)
    mm = s.groupby("dist").rssi.agg(["mean", "std"])
    ax.errorbar(mm.index + off, mm["mean"], yerr=mm["std"], color=COL[m], marker=MRK[m], ms=4,
                lw=1.5, capsize=2, label=LBL[m], ls="-" if m == "LOW_LATENCY" else "--")
dd = np.linspace(1, 10, 50)
ax.plot(dd, A - 10 * n * np.log10(dd), color="#666666", lw=0.8, ls=":",
        label=f"fit: {A:.0f} dBm $-$ 10·{n:.2f}·log$_{{10}}$d")
ax.set_xticks([1, 5, 10]); ax.set_xlabel("Distance (m)"); ax.set_ylabel("Mean RSSI of TEST01 (dBm)")
ax.legend(frameon=False, fontsize=7)
fig.tight_layout(); fig.savefig(f"{OUT}/fig_rssi.pdf"); plt.close(fig)

# Fig 4: gaps between successive TEST01 detections (CDF)
fig, ax = plt.subplots(figsize=(3.3, 1.9))
for m in MODES:
    g = np.sort(G[G["mode"] == m].gap_ms.to_numpy() / 1000)
    ax.step(g, np.arange(1, len(g) + 1) / len(g), where="post", color=COL[m], lw=1.5,
            ls="-" if m == "LOW_LATENCY" else "--", label=LBL[m])
ax.set_xscale("log"); ax.set_xlabel("Gap between successive detections (s, log)")
ax.set_ylabel("CDF"); ax.legend(frameon=False, loc="lower right")
fig.tight_layout(); fig.savefig(f"{OUT}/fig_gaps.pdf"); plt.close(fig)
print("done")

# ================= Extended analysis =================
from scipy.stats import mannwhitneyu, spearmanr
stats_lines = []
# TTFD and hits: LL vs LP pooled over distances (n=9 each), two-sided Mann-Whitney U
for col in ["ttfd_s", "hits"]:
    ll = S[S["mode"] == "LOW_LATENCY"][col]; lp = S[S["mode"] == "LOW_POWER"][col]
    U, p = mannwhitneyu(ll, lp, alternative="two-sided")
    stats_lines.append(f"{col}: LL median={ll.median():.2f}, LP median={lp.median():.2f}, U={U:.0f}, p={p:.4f}")
# RSSI vs distance, Spearman per mode
for m in MODES:
    s = S[S["mode"] == m]; r, p = spearmanr(s.dist, s.rssi)
    stats_lines.append(f"RSSI~dist {m}: rho={r:.2f}, p={p:.5f}")
# within-session RSSI SD
stats_lines.append("within-session RSSI SD by mode/dist:\n" +
                   S.groupby(["mode", "dist"]).rssi_sd.mean().round(2).to_string())
# known-device hits per second vs RSSI (reception) and LL/LP ratio
ratio = S.groupby(["mode", "dist"]).hits.mean().unstack(0)
stats_lines.append("LL/LP hit ratio by distance:\n" + (ratio.LOW_LATENCY / ratio.LOW_POWER).round(2).to_string())
# distinct IDs vs fixed window
idw = S.groupby("mode")[[f"ids{w}" for w in FIXED_WINDOWS]].agg(["mean", "std"]).round(2)
stats_lines.append("distinct IDs by window:\n" + idw.to_string())
open(f"{OUT}/stats.txt", "w").write("\n".join(stats_lines)); print("\n".join(stats_lines))

# Fig 5: distinct identifiers vs fixed window (known device = 1)
fig, ax = plt.subplots(figsize=(3.3, 1.9))
for m in MODES:
    mu = [S[S["mode"] == m][f"ids{w}"].mean() for w in FIXED_WINDOWS]
    sd = [S[S["mode"] == m][f"ids{w}"].std() for w in FIXED_WINDOWS]
    ax.errorbar(FIXED_WINDOWS, mu, yerr=sd, color=COL[m], marker=MRK[m], ms=4, lw=1.5, capsize=2,
                ls="-" if m == "LOW_LATENCY" else "--", label=LBL[m])
ax.axhline(1, color="#666666", lw=0.8, ls=":"); ax.text(60, 1.12, "known devices (ground truth)", ha="right", fontsize=6.5, color="#666666")
ax.set_xticks(FIXED_WINDOWS); ax.set_xlabel("Observation window from scan start (s)")
ax.set_ylabel("Distinct identifiers"); ax.set_ylim(0, 6.5); ax.legend(frameon=False, loc="upper left", fontsize=7)
fig.tight_layout(); fig.savefig(f"{OUT}/fig_ids.pdf"); plt.close(fig)

# Fig 6: detection timeline (raster), trial 1 of each condition
fig, ax = plt.subplots(figsize=(7.0, 1.7))
yt, yl = [], []
for i, (m, dist) in enumerate([(m, d_) for m in MODES for d_ in [1, 5, 10]]):
    k = adv[(adv.scan_mode == m) & (adv.distance_m == dist) & (adv.trial == 1) & (adv.test_id == KNOWN)]
    y = 5 - i
    ax.vlines(k.timestamp_ms / 1000, y - 0.35, y + 0.35, color=COL[m], lw=0.7)
    yt.append(y); yl.append(f"{'LL' if m == 'LOW_LATENCY' else 'LP'} {dist} m")
ax.set_yticks(yt); ax.set_yticklabels(yl); ax.set_xlim(0, 60); ax.set_xlabel("Time since scan start (s)")
ax.grid(axis="y", visible=False)
fig.tight_layout(); fig.savefig(f"{OUT}/fig_raster.pdf"); plt.close(fig)
