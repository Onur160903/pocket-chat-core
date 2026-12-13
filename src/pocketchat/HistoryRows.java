package pocketchat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Project one session's history. Use positive, monotonic server IDs when available. */
public final class HistoryRows {
    private HistoryRows() {}

    public static final class Row {
        public final long id;
        public final String role, text, kind;

        public Row(long id, String role, String text, String kind) {
            this.id = id;
            this.role = role;
            this.text = text;
            this.kind = kind;
        }
    }

    /** First visible occurrence wins. Preserve input order if any visible ID is missing. */
    public static List<Row> visible(List<Row> input) {
        List<Row> result = new ArrayList<>();
        Set<Long> ids = new HashSet<>();
        boolean allIds = true;
        for (Row row : input) {
            if (!"user".equals(row.role) && !"assistant".equals(row.role)) continue;
            if (!"".equals(row.kind) && !"message".equals(row.kind)
                    && !"conversation".equals(row.kind)) continue;
            if (row.id > 0 && !ids.add(row.id)) continue;
            if (row.id <= 0) allIds = false;
            result.add(row);
        }
        if (allIds) Collections.sort(result, (a, b) -> Long.compare(a.id, b.id));
        return result;
    }
}
