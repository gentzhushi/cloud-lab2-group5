#!/usr/bin/env python3
"""Group 5 - aggregates group5/results/summary.csv into tables and charts.

Usage (from the repository root):  python3 group5/analyze.py
Needs: pandas, matplotlib
"""
import os
import pandas as pd
import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "results")
FIG = os.path.join(HERE, "figures")
os.makedirs(FIG, exist_ok=True)

# fixed categorical order (colour follows the policy, never its rank)
POLICIES = ["LoadBalanced", "MostFull", "FirstFit", "LeastFull", "Random", "LoadBalancedCpuOnly"]
LABEL = {"LoadBalanced": "Load-Balanced (ours)", "MostFull": "MostFull (example default)",
         "FirstFit": "FirstFit", "LeastFull": "LeastFull", "Random": "Random",
         "LoadBalancedCpuOnly": "Load-Balanced, CPU only (ablation)"}
COLOR = dict(zip(POLICIES, ["#257de0", "#f47230", "#00b894", "#f2a600", "#ee7fac", "#6a4ce2"]))
MARK = dict(zip(POLICIES, ["o", "s", "^", "D", "v", "P"]))

plt.rcParams.update({"font.size": 10, "axes.spines.top": False, "axes.spines.right": False,
                     "axes.grid": True, "grid.color": "#e6e6e6", "grid.linewidth": 0.8,
                     "axes.edgecolor": "#999999", "axes.labelcolor": "#191919",
                     "xtick.color": "#666666", "ytick.color": "#666666", "legend.frameon": False})

d = pd.read_csv(os.path.join(RES, "summary.csv"))
d["vm_util_used_pct"] = 100 * d["snap_vms_used"] / d["snap_vms_total"]

METRICS = {
    "failed": "Failed placements",
    "decision_us": "Placement decision time (µs / container)",
    "snap_vm_jain": "Jain fairness of VM CPU load (initial placement)",
    "snap_vm_cpu_std": "Std. dev. of VM CPU load (initial placement)",
    "snap_vm_cpu_max": "Max VM CPU load (initial placement)",
    "snap_vm_ram_std": "Std. dev. of VM RAM load (initial placement)",
    "snap_host_cpu_std": "Std. dev. of host CPU load (initial placement)",
    "snap_host_cpu_max": "Max host CPU load (initial placement)",
    "vm_util_used_pct": "VMs that received containers (%)",
    "snap_hosts_used": "Hosts running containers",
    "avg_vm_util_std": "Std. dev. of VM utilisation, 24 h average",
    "avg_vm_util_max": "Max VM utilisation, 24 h average",
    "avg_host_util_std": "Std. dev. of host utilisation, 24 h average",
    "avg_active_hosts": "Active hosts, 24 h average",
    "energy_kwh": "Energy (kWh / 24 h)",
    "container_migrations": "Container migrations (24 h)",
    "new_vms": "VMs created during the run",
}

# ---------- tables: mean and std over the 5 PlanetLab days ----------
agg = d.groupby(["mode", "containers", "policy"])[list(METRICS)].agg(["mean", "std"])
agg.to_csv(os.path.join(RES, "aggregated_mean_std.csv"))
mean = d.groupby(["mode", "containers", "policy"])[list(METRICS)].mean().round(4)
mean.to_csv(os.path.join(RES, "aggregated_mean.csv"))


def line_chart(mode, metric, fname, ylabel=None, policies=POLICIES, ylim0=True):
    sub = d[d["mode"] == mode]
    g = sub.groupby(["policy", "containers"])[metric].agg(["mean", "std"]).reset_index()
    fig, ax = plt.subplots(figsize=(6.4, 4.4), dpi=200)
    for p in policies:
        r = g[g["policy"] == p].sort_values("containers")
        if r.empty:
            continue
        lw = 2.6 if p == "LoadBalanced" else 1.6
        ax.errorbar(r["containers"], r["mean"], yerr=r["std"].fillna(0), label=LABEL[p], color=COLOR[p],
                    marker=MARK[p], markersize=6, linewidth=lw, capsize=3, elinewidth=1,
                    markeredgecolor="white", markeredgewidth=1, zorder=3 if p == "LoadBalanced" else 2)
    ax.set_xlabel("Number of containers (20 hosts, 25 VMs)")
    ax.set_ylabel(ylabel or METRICS[metric])
    ax.set_xticks(sorted(sub["containers"].unique()))
    if ylim0:
        ax.set_ylim(bottom=0)
    ax.legend(fontsize=8, ncol=3, loc="upper center", bbox_to_anchor=(0.5, -0.17))
    fig.tight_layout()
    fig.savefig(os.path.join(FIG, fname))
    plt.close(fig)


line_chart("static", "snap_vm_jain", "01_initial_jain_fairness.png", "Jain fairness index (1 = perfectly even)")
line_chart("static", "snap_vm_cpu_std", "02_initial_vm_cpu_std.png")
line_chart("static", "snap_vm_cpu_max", "03_initial_vm_cpu_max.png")
line_chart("static", "vm_util_used_pct", "04_vms_used_pct.png")
line_chart("static", "avg_vm_util_std", "05_static_24h_vm_util_std.png")
line_chart("static", "energy_kwh", "06_static_energy.png")
line_chart("dynamic", "container_migrations", "07_dynamic_container_migrations.png")
line_chart("dynamic", "energy_kwh", "08_dynamic_energy.png")
line_chart("dynamic", "new_vms", "09_dynamic_new_vms.png")
line_chart("static", "decision_us", "10_decision_time.png")
line_chart("static", "snap_vm_ram_std", "12_initial_vm_ram_std.png")

# ---------- 24 h time series, static mode, 150 containers, day 0 ----------
fig, ax = plt.subplots(figsize=(6.4, 4.2), dpi=200)
for p in ["LoadBalanced", "MostFull", "FirstFit", "LeastFull"]:
    f = os.path.join(RES, "timeseries", f"timeseries_{p}_static_20h_25vm_150c.csv")
    if not os.path.exists(f):
        continue
    t = pd.read_csv(f)
    ax.plot(t["time_h"], t["vm_std"], label=LABEL[p], color=COLOR[p], linewidth=2.4 if p == "LoadBalanced" else 1.5)
ax.set_xlabel("Simulated time (hours)")
ax.set_ylabel("Std. dev. of VM utilisation")
ax.set_xlim(0, 24)
ax.set_ylim(bottom=0)
ax.legend(fontsize=8, ncol=2, loc="upper center", bbox_to_anchor=(0.5, -0.18))
fig.tight_layout()
fig.savefig(os.path.join(FIG, "11_timeseries_vm_std_150c.png"))
plt.close(fig)


# ---------- headline comparison table (markdown) ----------
rows = []
for mode in ["static", "dynamic"]:
    for c in sorted(d["containers"].unique()):
        for p in POLICIES:
            r = d[(d["mode"] == mode) & (d["containers"] == c) & (d["policy"] == p)]
            if r.empty:
                continue
            rows.append({"mode": mode, "containers": c, "policy": p, **{k: r[k].mean() for k in METRICS}})
pd.DataFrame(rows).round(4).to_csv(os.path.join(RES, "headline_table.csv"), index=False)
print("Wrote tables to", RES, "and figures to", FIG)
