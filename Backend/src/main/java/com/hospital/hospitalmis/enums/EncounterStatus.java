package com.hospital.hospitalmis.enums;

import java.util.Locale;

import com.hospital.hospitalmis.dto.exception.AppException;


public enum EncounterStatus {
    WAITING,
    IN_PROGRESS,
    COMPLETED;

    public boolean canTransitionTo(EncounterStatus nextStatus){
        return switch(this){
            case WAITING ->
                nextStatus == IN_PROGRESS;
            case IN_PROGRESS ->
                nextStatus == COMPLETED;
            case COMPLETED ->
                false;
        };
    }
     public static EncounterStatus fromString(String value) {
        if(value == null || value.isBlank()){
            throw new AppException(400, "Chuỗi không hợp lệ.");
        }
        value = value.trim().toUpperCase(Locale.ROOT);
        if(value.equals("WAITING")){
            return EncounterStatus.WAITING;
        }
        if(value.equals("IN_PROGRESS")){
            return EncounterStatus.IN_PROGRESS;
        }
        if(value.equals("COMPLETED")){
            return EncounterStatus.COMPLETED;
        }
        throw new AppException(400, "Chuỗi không hợp lệ!");
    }
}
