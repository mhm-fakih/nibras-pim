package com.nibras.pim.web;

import com.nibras.pim.service.MyWorkService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The "My work" board (docs/dev/work-inbox.md). */
@RestController
@RequestMapping("/api/board/my-work")
public class MyWorkController {

    private final MyWorkService service;

    public MyWorkController(MyWorkService service) {
        this.service = service;
    }

    /** {@code column}: next / doing / waiting / done, or null to keep the status; {@code setGoal}
     *  with {@code goalId} null takes the task out of its goal. */
    public record MoveRequest(Long taskId, String column, Boolean setGoal, Long goalId) {
    }

    @GetMapping
    public MyWorkService.Board board() {
        return service.board();
    }

    @PostMapping("/move")
    public void move(@RequestBody MoveRequest body) {
        service.move(body.taskId(), body.column(), Boolean.TRUE.equals(body.setGoal()), body.goalId());
    }

    @PostMapping("/defer/{taskId}")
    public void defer(@PathVariable Long taskId) {
        service.defer(taskId);
    }
}
