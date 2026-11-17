package com.qmdm.dto.hmdm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class DeviceEnrollOptions {
    private String customer;
    private String configuration;
    private List<String> groups;

    public void setGroups(String[] groups) {
        if (groups == null) {
            this.groups = null;
            return;
        }
        this.groups = new LinkedList<>();
        for (String group : groups) {
            this.groups.add(group);
        }
    }

    public void setGroups(Set<String> groups) {
        if (groups == null) {
            this.groups = null;
            return;
        }
        this.groups = new LinkedList<>(groups);
    }

    public void setGroups(String groups) {
        if (groups == null) {
            this.groups = null;
            return;
        }
        String[] groupArray = groups.split(",");
        setGroups(groupArray);
    }

    public Set<String> getGroupSet() {
        if (groups == null) {
            return null;
        }
        return new HashSet<>(groups);
    }
}
