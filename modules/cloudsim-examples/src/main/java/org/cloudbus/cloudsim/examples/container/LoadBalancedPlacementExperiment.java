package org.cloudbus.cloudsim.examples.container;

import org.cloudbus.cloudsim.Cloudlet;
import org.cloudbus.cloudsim.Log;
import org.cloudbus.cloudsim.UtilizationModelNull;
import org.cloudbus.cloudsim.VmAllocationPolicy;
import org.cloudbus.cloudsim.container.core.PowerContainerDatacenterCM;
import org.cloudbus.cloudsim.container.utils.IDs;
import org.cloudbus.cloudsim.core.CloudSim;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Experiment driver for the Load-Balanced Container Placement project (Group 5, Lab 2).
 * <p>
 * It runs the same scenario as {@link ContainerInitialPlacementTest} (same VM allocation, VM selection,
 * container selection and host selection policies, same overbooking factor), but lets us change:
 * the container placement policy, the number of hosts / VMs / containers, the PlanetLab day used as workload,
 * and whether the datacenter is allowed to migrate (consolidate) during the 24 h run.
 * <p>
 * Usage:
 * <pre>
 * java ... LoadBalancedPlacementExperiment &lt;policy&gt; &lt;hosts&gt; &lt;vms&gt; &lt;containers&gt; &lt;dayIndex&gt; &lt;static|dynamic&gt; &lt;resultsDir&gt;
 * </pre>
 * One run = one JVM (CloudSim keeps global id counters), see run_experiments.sh.
 */
public class LoadBalancedPlacementExperiment extends RunnerAbs {

    // Static because RunnerAbs runs the whole simulation inside its constructor.
    static String policy;
    static int nHosts, nVms, nContainers, dayIndex;
    static boolean migrations;
    static String resultsDir;
    static String workloadRoot;

    private static InstrumentedContainerAllocationPolicy instrumented;

    public static void main(String[] args) throws IOException {
        policy = args.length > 0 ? args[0] : "LoadBalanced";
        nHosts = args.length > 1 ? Integer.parseInt(args[1]) : ConstantsExamples.NUMBER_HOSTS;
        nVms = args.length > 2 ? Integer.parseInt(args[2]) : ConstantsExamples.NUMBER_VMS;
        nContainers = args.length > 3 ? Integer.parseInt(args[3]) : ConstantsExamples.NUMBER_CLOUDLETS;
        dayIndex = args.length > 4 ? Integer.parseInt(args[4]) : 0;
        migrations = args.length <= 5 || args[5].equals("dynamic");
        resultsDir = args.length > 6 ? args[6] : "results";
        workloadRoot = ContainerInitialPlacementTest.class.getClassLoader().getResource("workload/planetlab").getPath();

        new LoadBalancedPlacementExperiment();
    }

    LoadBalancedPlacementExperiment() {
        super(false, false, workloadRoot, resultsDir + "/raw",
                "MSThreshold-Under_0.80_0.70", policy, "VmMaxC", "MaxUsage", "FirstFit",
                80, "0", resultsDir + "/raw");
    }

    @Override
    protected void init(String inputFolder, double overBookingFactor) {
        try {
            CloudSim.init(1, Calendar.getInstance(), false);
            broker = HelperEx.createBroker(overBookingFactor);
            int brokerId = broker.getId();
            cloudletList = createCloudletsFromDay(brokerId, inputFolder, dayIndex, nContainers);
            containerList = HelperEx.createContainerList(brokerId, nContainers);
            vmList = HelperEx.createVmList(brokerId, nVms);
            hostList = HelperEx.createHostList(nHosts);
        } catch (Exception e) {
            e.printStackTrace();
            System.exit(1);
        }
    }

    /** Same as HelperEx.createContainerCloudletList, but reads the traces of one chosen PlanetLab day. */
    static List<Cloudlet> createCloudletsFromDay(int brokerId, String root, int day, int n) throws Exception {
        File[] days = new File(root).listFiles(File::isDirectory);
        Arrays.sort(days);
        File[] traces = days[day % days.length].listFiles();
        Arrays.sort(traces);
        List<Cloudlet> list = new ArrayList<>();
        UtilizationModelNull none = new UtilizationModelNull();
        for (int i = 0; i < n; i++) {
            Cloudlet c = new Cloudlet(IDs.pollId(Cloudlet.class), 216000000L * 1000, 1, 300L, 300L,
                    new UtilizationModelPlanetLabInMemoryExtended(traces[i].getAbsolutePath(), 300.0D), none, none);
            c.setUserId(brokerId);
            list.add(c);
        }
        return list;
    }

    @Override
    protected VmAllocationPolicy getContainerAllocationPolicy(String name) {
        instrumented = new InstrumentedContainerAllocationPolicy(vmList, getContainerPlacementPolicy(name));
        return instrumented;
    }

    @Override
    protected void start(String experimentName, String outputFolder, VmAllocationPolicy vmAllocationPolicy,
                         VmAllocationPolicy containerAllocationPolicy) {
        try {
            PowerContainerDatacenterCM dc = (PowerContainerDatacenterCM) HelperEx.createDatacenter("datacenter",
                    PowerContainerDatacenterCM.class, hostList, vmAllocationPolicy, containerAllocationPolicy,
                    getExperimentName(), ConstantsExamples.SCHEDULING_INTERVAL, outputFolder,
                    ConstantsExamples.VM_STARTTUP_DELAY, ConstantsExamples.CONTAINER_STARTTUP_DELAY);
            vmAllocationPolicy.setDatacenter(dc);
            dc.setDisableVmMigrations(false);
            dc.setDisableMigrations(!migrations);

            // snapshot at t = 50 s: after all containers are placed (t ~ 0.01 s + 0.4 s start-up)
            UtilizationSampler sampler = new UtilizationSampler("sampler", dc,
                    ConstantsExamples.SCHEDULING_INTERVAL, 50.0);

            broker.submitGuestList(vmList);
            broker.submitContainerList(containerList);
            broker.submitCloudletList(cloudletList.subList(0, containerList.size()));
            CloudSim.terminateSimulation(86400.0D);
            CloudSim.startSimulation();
            CloudSim.stopSimulation();

            writeResults(dc, sampler);
        } catch (Exception e) {
            e.printStackTrace();
            System.exit(1);
        }
    }

    private void writeResults(PowerContainerDatacenterCM dc, UtilizationSampler s) throws IOException {
        new File(resultsDir).mkdirs();
        String scenario = nHosts + "h_" + nVms + "vm_" + nContainers + "c";
        String mode = migrations ? "dynamic" : "static";

        File summary = new File(resultsDir, "summary.csv");
        boolean header = !summary.exists();
        try (PrintWriter w = new PrintWriter(new FileWriter(summary, true))) {
            if (header) {
                w.println("policy,mode,scenario,hosts,vms,containers,day,"
                        + "placed,failed,decision_us,"
                        + "snap_vm_cpu_mean,snap_vm_cpu_std,snap_vm_cpu_max,snap_vm_ram_mean,snap_vm_ram_std,snap_vm_jain,"
                        + "snap_vms_used,snap_vms_total,snap_used_vm_cpu_mean,snap_hosts_used,"
                        + "snap_host_cpu_mean,snap_host_cpu_std,snap_host_cpu_max,"
                        + "avg_vm_util_std,avg_vm_util_mean,avg_vm_util_max,avg_host_util_std,avg_host_util_mean,avg_host_util_max,"
                        + "avg_vm_hotspots,avg_host_hotspots,avg_active_hosts,"
                        + "energy_kwh,container_migrations,vm_migrations,new_vms");
            }
            w.println(String.format(Locale.US,
                    "%s,%s,%s,%d,%d,%d,%d,%d,%d,%.3f,%.5f,%.5f,%.5f,%.5f,%.5f,%.5f,%d,%d,%.5f,%d,%.5f,%.5f,%.5f,"
                            + "%.5f,%.5f,%.5f,%.5f,%.5f,%.5f,%.4f,%.4f,%.4f,%.4f,%d,%d,%d",
                    policy, mode, scenario, nHosts, nVms, nContainers, dayIndex,
                    s.snapContainers, instrumented.getFailures(), instrumented.getMeanDecisionMicros(),
                    s.snapVmCpuMean, s.snapVmCpuStd, s.snapVmCpuMax, s.snapVmRamMean, s.snapVmRamStd, s.snapVmCpuJain,
                    s.snapVmsUsed, s.snapVmsTotal, s.snapUsedVmCpuMean, s.snapHostsUsed,
                    s.snapHostCpuMean, s.snapHostCpuStd, s.snapHostCpuMax,
                    s.seriesMean(1), s.seriesMean(2), s.seriesMean(3), s.seriesMean(4), s.seriesMean(5), s.seriesMean(6),
                    s.seriesMean(7), s.seriesMean(8), s.seriesMean(9),
                    dc.getPower() / (3600 * 1000), dc.getContainerMigrationCount(), dc.getVmMigrationCount(),
                    dc.getNewlyCreatedVms()));
        }

        if (dayIndex == 0) {
            File ts = new File(resultsDir, "timeseries_" + policy + "_" + mode + "_" + scenario + ".csv");
            try (PrintWriter w = new PrintWriter(new FileWriter(ts))) {
                w.println("time_h,vm_std,vm_mean,vm_max,host_std,host_mean,host_max,vm_hot,host_hot,active_hosts");
                for (double[] r : s.series) {
                    w.println(String.format(Locale.US, "%.3f,%.5f,%.5f,%.5f,%.5f,%.5f,%.5f,%d,%d,%d",
                            r[0] / 3600.0, r[1], r[2], r[3], r[4], r[5], r[6], (int) r[7], (int) r[8], (int) r[9]));
                }
            }
        }
        Log.println("done");
        System.out.printf(Locale.US, "%s %s %s day%d: placed=%d failed=%d vmStd=%.3f hostStd=%.3f energy=%.2f%n",
                policy, mode, scenario, dayIndex, s.snapContainers, instrumented.getFailures(),
                s.snapVmCpuStd, s.snapHostCpuStd, dc.getPower() / 3.6e6);
    }
}
