package com.waygo.chat.service;

import com.waygo.chat.dto.ReportTextEvidence;
import java.util.List;

/** Returns only currently visible TEXT, never card secrets or transport metadata. */
public interface MessageReportService {
  List<ReportTextEvidence> evidence(long viewer, long messageId);
}
