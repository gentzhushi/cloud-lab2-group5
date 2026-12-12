package org.cloudbus.cloudsim.examples.container;

import org.cloudbus.cloudsim.container.core.ContainerDatacenter;
import org.cloudbus.cloudsim.core.CloudSim;
import org.cloudbus.cloudsim.core.CloudSimTags;
import org.cloudbus.cloudsim.core.GuestEntity;
import org.cloudbus.cloudsim.core.HostEntity;
import org.cloudbus.cloudsim.core.SimEntity;
import org.cloudbus.cloudsim.core.SimEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * A small CloudSim entity that wakes up periodically and records how evenly the workload is spread
 * over the VMs (container hosts) and the physical hosts. It also takes one "initial placement snapshot"
 * right after all containers have been placed (Group 5, Lab 2).
 */
public class UtilizationSampler extends SimEntity {

    enum Tag implements CloudSimTags { SNAPSHOT, SAMPLE }

    /** Threshold above which a VM / host is counted as a hotspot (same 0.80 as the example's VM policy). */
    public static final double HOTSPOT = 0.80;

    private final ContainerDatacenter datacenter;
    private final double interval;
    private final double snapshotTime;

    // ---- initial placement snapshot (reserved resources) ----
    public double snapVmCpuMean, snapVmCpuStd, snapVmCpuMax, snapVmRamMean, snapVmRamStd, snapVmCpuJain;
    public double snapHostCpuMean, snapHostCpuStd, snapHostCpuMax;
    public int snapVmsUsed, snapVmsTotal, snapContainers, snapHostsUsed;
    public double snapUsedVmCpuMean; // average CPU reservation of the VMs that actually got containers

    // ---- time series (actual PlanetLab demand) ----
    public final List<double[]> series = new ArrayList<>(); // time, vmStd, vmMean, vmMax, hostStd, hostMean, hostMax, vmHot, hostHot, activeHosts

    public UtilizationSampler(String name, ContainerDatacenter datacenter, double interval, double snapshotTime) {
        super(name);
        this.datacenter = datacenter;
        this.interval = interval;
        this.snapshotTime = snapshotTime;
    }

    @Override
    public void startEntity() {
        schedule(getId(), snapshotTime, Tag.SNAPSHOT);
        schedule(getId(), interval + 1.0, Tag.SAMPLE);
    }

    @Override
    public void processEvent(SimEvent ev) {
        if (ev.getTag() == Tag.SNAPSHOT) {
            snapshot();
        } else if (ev.getTag() == Tag.SAMPLE) {
            sample(CloudSim.clock());
            schedule(getId(), interval, Tag.SAMPLE);
        }
    }

    @Override
    public void shutdownEntity() { }

    private List<HostEntity> runningVms() {
        List<HostEntity> vms = new ArrayList<>();
        for (GuestEntity g : datacenter.getVmList()) {
            if (g instanceof HostEntity vm && g.getHost() != null) {
                vms.add(vm);
            }
        }
        return vms;
    }

    private void snapshot() {
        List<HostEntity> vms = runningVms();
        List<Double> cpu = new ArrayList<>();
        List<Double> ram = new ArrayList<>();
        List<Double> usedCpu = new ArrayList<>();
        int containers = 0;
        for (HostEntity vm : vms) {
            double c = (vm.getTotalMips() - vm.getGuestScheduler().getAvailableMips()) / vm.getTotalMips();
            double r = (double) vm.getGuestRamProvisioner().getUsedRam() / vm.getGuestRamProvisioner().getRam();
            cpu.add(c);
            ram.add(r);
            int n = vm.getGuestList().size();
            containers += n;
            if (n > 0) usedCpu.add(c);
        }
        snapVmsTotal = vms.size();
        snapVmsUsed = usedCpu.size();
        snapContainers = containers;
        snapVmCpuMean = mean(cpu);
        snapVmCpuStd = std(cpu);
        snapVmCpuMax = max(cpu);
        snapVmRamMean = mean(ram);
        snapVmRamStd = std(ram);
        snapVmCpuJain = jain(cpu);
        snapUsedVmCpuMean = mean(usedCpu);

        List<Double> hostCpu = new ArrayList<>();
        for (HostEntity host : datacenter.getHostList()) {
            if (host.getGuestList().isEmpty()) continue;
            double reserved = 0;
            boolean hasContainers = false;
            for (GuestEntity g : host.getGuestList()) {
                if (g instanceof HostEntity vm) {
                    reserved += vm.getTotalMips() - vm.getGuestScheduler().getAvailableMips();
                    if (!vm.getGuestList().isEmpty()) hasContainers = true;
                }
            }
            if (hasContainers) snapHostsUsed++;
            hostCpu.add(reserved / host.getTotalMips());
        }
        snapHostCpuMean = mean(hostCpu);
        snapHostCpuStd = std(hostCpu);
        snapHostCpuMax = max(hostCpu);
    }

    private void sample(double time) {
        List<HostEntity> vms = runningVms();
        List<Double> vmUtil = new ArrayList<>();
        int vmHot = 0;
        for (HostEntity vm : vms) {
            double demand = 0;
            for (GuestEntity c : vm.getGuestList()) {
                demand += c.getTotalUtilizationOfCpuMips(time);
            }
            double u = demand / vm.getTotalMips();
            vmUtil.add(u);
            if (u > HOTSPOT) vmHot++;
        }
        List<Double> hostUtil = new ArrayList<>();
        int hostHot = 0;
        for (HostEntity host : datacenter.getHostList()) {
            if (host.getGuestList().isEmpty()) continue;
            double demand = 0;
            for (GuestEntity g : host.getGuestList()) {
                if (g instanceof HostEntity vm) {
                    for (GuestEntity c : vm.getGuestList()) {
                        demand += c.getTotalUtilizationOfCpuMips(time);
                    }
                }
            }
            double u = demand / host.getTotalMips();
            hostUtil.add(u);
            if (u > HOTSPOT) hostHot++;
        }
        series.add(new double[]{time, std(vmUtil), mean(vmUtil), max(vmUtil),
                std(hostUtil), mean(hostUtil), max(hostUtil), vmHot, hostHot, hostUtil.size()});
    }

    // ---- small statistics helpers ----
    static double mean(List<Double> xs) {
        if (xs.isEmpty()) return 0;
        double s = 0;
        for (double x : xs) s += x;
        return s / xs.size();
    }

    static double std(List<Double> xs) {
        if (xs.isEmpty()) return 0;
        double m = mean(xs), s = 0;
        for (double x : xs) s += (x - m) * (x - m);
        return Math.sqrt(s / xs.size());
    }

    static double max(List<Double> xs) {
        double m = 0;
        for (double x : xs) m = Math.max(m, x);
        return m;
    }

    /** Jain's fairness index: 1 = perfectly even, 1/n = everything on one machine. */
    static double jain(List<Double> xs) {
        double s = 0, s2 = 0;
        for (double x : xs) { s += x; s2 += x * x; }
        return s2 == 0 ? 0 : (s * s) / (xs.size() * s2);
    }

    public double seriesMean(int col) {
        if (series.isEmpty()) return 0;
        double s = 0;
        for (double[] r : series) s += r[col];
        return s / series.size();
    }
}
