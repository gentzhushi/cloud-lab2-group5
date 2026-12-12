package org.cloudbus.cloudsim.examples.container;

import org.cloudbus.cloudsim.VmScheduler;
import org.cloudbus.cloudsim.core.GuestEntity;
import org.cloudbus.cloudsim.core.HostEntity;
import org.cloudbus.cloudsim.selectionPolicies.SelectionPolicy;

import java.util.List;
import java.util.Set;

/**
 * Load-Balanced Container Placement Algorithm (Group 5, Lab 2).
 * <p>
 * Chooses the container host (a {@link org.cloudbus.cloudsim.container.core.ContainerVm}) for a new container
 * by looking at CPU utilization, memory requirements and resource availability at the same time.
 * <p>
 * For every candidate VM {@code v} and the container {@code c} being placed:
 * <ol>
 *   <li><b>Feasibility filter</b> (resource availability): the VM must have a PE large enough for the container,
 *       enough free MIPS and enough free RAM. Infeasible VMs are skipped.</li>
 *   <li><b>Projected utilizations</b> after placing {@code c} on {@code v}:
 *       <pre>
 *       U_cpu  = (usedMips(v) + mips(c)) / totalMips(v)
 *       U_ram  = (usedRam(v)  + ram(c))  / totalRam(v)
 *       U_host = (container MIPS already placed on v's physical host + mips(c)) / totalMips(host)
 *       </pre></li>
 *   <li><b>Score</b> (lower is better):
 *       <pre>
 *       score = W_CPU*U_cpu + W_RAM*U_ram + W_HOST*U_host + W_BAL*|U_cpu - U_ram|
 *       </pre>
 *       The first three terms spread load (balancing). The last term prefers VMs where CPU and RAM stay in
 *       proportion, so neither resource is left stranded (better resource utilization).</li>
 *   <li><b>Soft cap</b>: if a projected utilization exceeds {@link #utilizationCap}, a penalty of 1 is added,
 *       so a VM is pushed above the cap only when no VM below the cap can take the container.</li>
 *   <li>The VM with the lowest score is returned (ties: the one with more free MIPS).</li>
 * </ol>
 *
 * @author Group 5 - Florian Saqipi, Adonis Xhemajli, Gent Zhushi
 */
public class SelectionPolicyLoadBalanced<T extends HostEntity> implements SelectionPolicy<T> {

    public static final double DEFAULT_W_CPU = 0.4;
    public static final double DEFAULT_W_RAM = 0.3;
    public static final double DEFAULT_W_HOST = 0.2;
    public static final double DEFAULT_W_BAL = 0.1;
    public static final double DEFAULT_CAP = 0.9;

    private final double wCpu;
    private final double wRam;
    private final double wHost;
    private final double wBal;
    private final double utilizationCap;

    public SelectionPolicyLoadBalanced() {
        this(DEFAULT_W_CPU, DEFAULT_W_RAM, DEFAULT_W_HOST, DEFAULT_W_BAL, DEFAULT_CAP);
    }

    public SelectionPolicyLoadBalanced(double wCpu, double wRam, double wHost, double wBal, double utilizationCap) {
        this.wCpu = wCpu;
        this.wRam = wRam;
        this.wHost = wHost;
        this.wBal = wBal;
        this.utilizationCap = utilizationCap;
    }

    @Override
    public T select(List<T> candidates, Object obj, Set<T> excludedCandidates) {
        GuestEntity container = (obj instanceof GuestEntity g) ? g : null;
        double reqMips = container != null ? container.getTotalMips() : 0;
        double reqMaxPeMips = container != null ? container.getCurrentRequestedMaxMips() : 0;
        int reqRam = container != null ? container.getCurrentRequestedRam() : 0;

        T best = null;
        double bestScore = Double.MAX_VALUE;
        double bestAvailMips = -1;

        for (T candidate : candidates) {
            if (excludedCandidates.contains(candidate)) {
                continue;
            }
            VmScheduler scheduler = candidate.getGuestScheduler();
            double totalMips = candidate.getTotalMips();
            double availMips = scheduler.getAvailableMips();
            int totalRam = candidate.getGuestRamProvisioner().getRam();
            int availRam = candidate.getGuestRamProvisioner().getAvailableRam();

            // 1) Feasibility filter (resource availability)
            if (totalMips <= 0 || totalRam <= 0
                    || scheduler.getPeCapacity() < reqMaxPeMips
                    || availMips < reqMips
                    || availRam < reqRam) {
                continue;
            }

            // 2) Projected utilizations
            double uCpu = (totalMips - availMips + reqMips) / totalMips;
            double uRam = (double) (totalRam - availRam + reqRam) / totalRam;
            double uHost = projectedPhysicalHostLoad(candidate, reqMips);

            // 3) Weighted score
            double score = wCpu * uCpu + wRam * uRam + wHost * uHost + wBal * Math.abs(uCpu - uRam);

            // 4) Soft utilization cap
            if (uCpu > utilizationCap || uRam > utilizationCap) {
                score += 1.0;
            }

            if (score < bestScore - 1e-12
                    || (Math.abs(score - bestScore) <= 1e-12 && availMips > bestAvailMips)) {
                bestScore = score;
                bestAvailMips = availMips;
                best = candidate;
            }
        }
        return best;
    }

    /**
     * Container load (MIPS) of the physical host that runs this VM, including the new container,
     * divided by the host's total MIPS. Returns 0 if the VM is not (yet) on a physical host.
     */
    private double projectedPhysicalHostLoad(T candidate, double reqMips) {
        if (!(candidate instanceof GuestEntity vmAsGuest) || vmAsGuest.getHost() == null) {
            return 0.0;
        }
        HostEntity physicalHost = vmAsGuest.getHost();
        double hostTotal = physicalHost.getTotalMips();
        if (hostTotal <= 0) {
            return 0.0;
        }
        double containerMipsOnHost = 0.0;
        for (GuestEntity guest : physicalHost.getGuestList()) {
            if (guest instanceof HostEntity vm) {
                containerMipsOnHost += vm.getTotalMips() - vm.getGuestScheduler().getAvailableMips();
            }
        }
        return (containerMipsOnHost + reqMips) / hostTotal;
    }
}
