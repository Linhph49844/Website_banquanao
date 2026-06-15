package com.example.datn_meta.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public class DraftRequest {
    
    @JsonProperty("draftId")
    private String draftId;
    
    @JsonProperty("draftName")
    private String draftName;
    
    @JsonProperty("draftData")
    private Object draftData; // Can be any JSON object
    
    // Constructors
    public DraftRequest() {}
    
    public DraftRequest(String draftId, String draftName, Object draftData) {
        this.draftId = draftId;
        this.draftName = draftName;
        this.draftData = draftData;
    }
    
    // Getters and Setters
    public String getDraftId() {
        return draftId;
    }
    
    public void setDraftId(String draftId) {
        this.draftId = draftId;
    }
    
    public String getDraftName() {
        return draftName;
    }
    
    public void setDraftName(String draftName) {
        this.draftName = draftName;
    }
    
    public Object getDraftData() {
        return draftData;
    }
    
    public void setDraftData(Object draftData) {
        this.draftData = draftData;
    }
}