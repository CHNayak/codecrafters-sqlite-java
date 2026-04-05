package model;

import java.util.List;  

 public record LeafTableCell( long payloadLength, long rowId, List<Long> serialTypes, List<byte[]> fields) {}