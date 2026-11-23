package com.wisedata.harness.skill;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class SkillDescriptor {
    private String id;
    private String name;
    private String lineOfBusiness;
    private String description;
    private String[] toolNames;
}