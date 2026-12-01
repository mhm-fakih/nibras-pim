package com.nibras.pim.service;

import com.nibras.pim.domain.Task;
import com.nibras.pim.domain.lookup.WorkStatus;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class WorkInboxRulesTest {

    @Test
    void hintsAreRemovedFromTheText() {
        assertThat(CaptureService.stripHints("Call the bank >FIN about the loan >t12"))
                .isEqualTo("Call the bank about the loan");
        assertThat(CaptureService.stripHints("a>b stays, 3 > 2 stays")).isEqualTo("a>b stays, 3 > 2 stays");
        assertThat(CaptureService.stripHints("مراجعة الملف >g45")).isEqualTo("مراجعة الملف");
    }

    @Test
    void statusDecidesTheColumn() {
        assertThat(MyWorkService.column(task(null, null))).isEqualTo(MyWorkService.NEXT);
        assertThat(MyWorkService.column(task("not-s", null))).isEqualTo(MyWorkService.NEXT);
        assertThat(MyWorkService.column(task("inp", null))).isEqualTo(MyWorkService.DOING);
        assertThat(MyWorkService.column(task("pending", null))).isEqualTo(MyWorkService.WAITING);
        assertThat(MyWorkService.column(task("done", null))).isEqualTo(MyWorkService.DONE);
        assertThat(MyWorkService.column(task("def", null))).isNull();
        assertThat(MyWorkService.column(task("dismissed", null))).isNull();
        // completed on the phone (stamped, status left open) counts as done
        assertThat(MyWorkService.column(task("not-s", LocalDateTime.now()))).isEqualTo(MyWorkService.DONE);
        assertThat(MyWorkService.column(task("froz", LocalDateTime.now()))).isNull();
    }

    private static Task task(String status, LocalDateTime completedOn) {
        Task t = new Task();
        if (status != null) {
            WorkStatus s = new WorkStatus();
            s.setCode(status);
            t.setStatus(s);
        }
        t.setCompletedOn(completedOn);
        return t;
    }
}
