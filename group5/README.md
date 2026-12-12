# Group 5 – Load-Balanced Container Placement (Lab 2)

Course: Resource Management in Cloud Computing · Group 5: Florian Saqipi, Adonis Xhemajli, Gent Zhushi

Task: inside the CloudSim example `ContainerInitialPlacementTest.java`, implement a **Load-Balanced Container
Placement Algorithm** that assigns containers based on CPU utilization, memory requirements and resource
availability, to balance the workload and maximize resource utilization.

This repository is CloudSim 7.0.1 (github.com/Cloudslab/cloudsim, commit `703cf19`) with our changes on top.

## What we changed

All paths are under `modules/`.

| File | Change |
|---|---|
| `cloudsim-examples/.../container/SelectionPolicyLoadBalanced.java` | **New. The algorithm.** |
| `cloudsim-examples/.../container/ContainerInitialPlacementTest.java` | Uses `LoadBalanced` as the container placement policy (it was `MostFull`). The second argument picks another policy. |
| `cloudsim-examples/.../container/RunnerAbs.java` | Registers the `LoadBalanced` and `LoadBalancedCpuOnly` (ablation) policy names. |
| `cloudsim-examples/.../container/InstrumentedContainerAllocationPolicy.java` | New. Same allocation as before, but it also times each placement decision and counts failures. |
| `cloudsim-examples/.../container/UtilizationSampler.java` | New. A CloudSim entity that records the initial-placement snapshot and samples the load every 300 s. |
| `cloudsim-examples/.../container/LoadBalancedPlacementExperiment.java` | New. Runs one experiment (policy, hosts, VMs, containers, workload day, static or dynamic). |
| `cloudsim/.../PowerContainerVmAllocationPolicyMigrationAbstractContainerAdded.java` | **Bug fix in CloudSim.** It created a migration entry with a `null` container, which crashed the example with a NullPointerException once a container needed a new VM (100+ containers). |
| `cloudsim/.../ContainerDatacenterBroker.java` | **Bug fix in CloudSim.** `processNewVmCreate` looked up the new VM before adding it, then logged it (NullPointerException). |

## The algorithm in one paragraph

For each container `c`, every VM `v` that can hold it (a PE big enough, enough free MIPS and RAM) gets a score
for the state *after* placing `c`:

```
U_cpu  = (used MIPS of v + MIPS of c) / MIPS of v
U_ram  = (used RAM of v  + RAM of c)  / RAM of v
U_host = (container MIPS on v's physical host + MIPS of c) / MIPS of that host
score  = 0.4·U_cpu + 0.3·U_ram + 0.2·U_host + 0.1·|U_cpu − U_ram|   (+1 if U_cpu or U_ram > 0.9)
```

The container goes to the VM with the lowest score.

## How to run

Requires JDK 21 and Maven.

```bash
# build
mvn -DskipTests install

# the example itself (now uses the Load-Balanced policy)
cd modules/cloudsim-examples
mvn -q dependency:build-classpath -Dmdep.outputFile=cp.txt
java -cp target/classes:$(cat cp.txt) org.cloudbus.cloudsim.examples.container.ContainerInitialPlacementTest
#   -> logs in /tmp/ContainerInitialPlacementTestResults

# all experiments (6 policies × 5 loads × 5 PlanetLab days × static/dynamic = 300 runs, ~2 min on 4 cores)
cd ../..
./group5/run_experiments.sh 4
pip install pandas matplotlib
python3 group5/analyze.py
```

## Output

- `group5/results/summary.csv` – one row per run (300 rows)
- `group5/results/aggregated_mean_std.csv`, `headline_table.csv` – means (and std) over the 5 days
- `group5/results/timeseries/` – 24 h time series (day 0)
- `group5/figures/` – charts, flowchart (`00_flowchart.png`) and architecture (`00_architecture.png`)
- `group5/diagrams/` – Graphviz sources of the two diagrams
