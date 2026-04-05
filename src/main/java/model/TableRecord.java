package model;

import java.util.List;


public record TableRecord(long rowId, List<String> values) {}