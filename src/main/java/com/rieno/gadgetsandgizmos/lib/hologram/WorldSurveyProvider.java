package com.rieno.gadgetsandgizmos.lib.hologram;

import java.util.Map;

// A device supplies the same survey to graphs and both Lua runtimes
public interface WorldSurveyProvider{
    WorldSurvey survey();
    default Map<String, Object> surveyData(){ return survey().data(); }
}
