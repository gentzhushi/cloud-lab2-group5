package org.cloudbus.cloudsim.examples.container;

import org.cloudbus.cloudsim.VmAllocationWithSelectionPolicy;
import org.cloudbus.cloudsim.core.GuestEntity;
import org.cloudbus.cloudsim.core.HostEntity;
import org.cloudbus.cloudsim.selectionPolicies.SelectionPolicy;

import java.util.List;

/**
 * Container allocation policy (container -> VM) that delegates the choice to a {@link SelectionPolicy}
 * exactly like {@link VmAllocationWithSelectionPolicy}, but also measures how long each placement decision
 * takes and how many placements fail. Used to compare placement policies fairly (Group 5, Lab 2).
 */
public class InstrumentedContainerAllocationPolicy extends VmAllocationWithSelectionPolicy {

    private long totalDecisionNanos = 0;
    private int decisions = 0;
    private int failures = 0;

    public InstrumentedContainerAllocationPolicy(List<? extends HostEntity> list, SelectionPolicy<HostEntity> policy) {
        super(list, policy);
    }

    @Override
    public boolean allocateHostForGuest(GuestEntity guest) {
        long start = System.nanoTime();
        HostEntity host = findHostForGuest(guest);
        totalDecisionNanos += System.nanoTime() - start;
        decisions++;
        boolean ok = allocateHostForGuest(guest, host);
        if (!ok) {
            failures++;
        }
        return ok;
    }

    public int getDecisions() { return decisions; }
    public int getFailures() { return failures; }
    public double getMeanDecisionMicros() { return decisions == 0 ? 0 : totalDecisionNanos / 1000.0 / decisions; }
    public double getTotalDecisionMillis() { return totalDecisionNanos / 1e6; }
}
