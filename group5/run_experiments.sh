#!/usr/bin/env bash
# Group 5 - Load-Balanced Container Placement: runs every policy x scenario x workload day x mode.
# Usage (from the repository root):  ./group5/run_experiments.sh [parallel_jobs]
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/group5/results"
JOBS="${1:-4}"

cd "$ROOT"
mvn -q -DskipTests install
( cd modules/cloudsim-examples && mvn -q dependency:build-classpath -Dmdep.outputFile="$OUT.cp" )
CP="$ROOT/modules/cloudsim-examples/target/classes:$(cat "$OUT.cp")"
rm -rf "$OUT" && mkdir -p "$OUT/runs"

POLICIES="FirstFit MostFull LeastFull Random LoadBalancedCpuOnly LoadBalanced"
SCENARIOS="20:25:50 20:25:100 20:25:150 20:25:200 20:25:250"   # hosts:vms:containers (first one = the example's default)
DAYS="0 1 2 3 4"                                             # five different PlanetLab days
MODES="static dynamic"                                       # static = no migrations, dynamic = the example's consolidation

for m in $MODES; do for s in $SCENARIOS; do for d in $DAYS; do for p in $POLICIES; do
  IFS=: read -r h v c <<< "$s"
  echo "$p $h $v $c $d $m $OUT/runs/${p}_${m}_${h}_${v}_${c}_d${d}"
done; done; done; done | xargs -P "$JOBS" -L 1 bash -c \
  'java -cp "'"$CP"'" org.cloudbus.cloudsim.examples.container.LoadBalancedPlacementExperiment "$@" 2>&1 | grep -v "Picked up"' _

# merge the per-run CSV files
first=1
for f in "$OUT"/runs/*/summary.csv; do
  if [ $first = 1 ]; then cat "$f" > "$OUT/summary.csv"; first=0; else tail -n +2 "$f" >> "$OUT/summary.csv"; fi
done
mkdir -p "$OUT/timeseries" && cp "$OUT"/runs/*/timeseries_*.csv "$OUT/timeseries/"
rm -rf "$OUT/runs" "$OUT.cp"
echo "Results: $OUT/summary.csv ($(($(wc -l < "$OUT/summary.csv") - 1)) runs)"
