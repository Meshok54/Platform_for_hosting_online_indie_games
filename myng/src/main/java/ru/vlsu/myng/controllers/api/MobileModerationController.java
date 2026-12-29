package ru.vlsu.myng.controllers.api;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.JpaSort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import ru.vlsu.myng.dto.ModerationItem;
import ru.vlsu.myng.services.MobileAuthService.Account;
import ru.vlsu.myng.services.ModerationLogService;
import ru.vlsu.myng.services.ModerationVerdictService;
import ru.vlsu.myng.utils.PageLimits;

import java.util.List;

import static ru.vlsu.myng.config.MobileAuthConfig.PROFILE_PATH;

@RestController
@RequestMapping(PROFILE_PATH + "/moderation")
@RequiredArgsConstructor
public class MobileModerationController {
    private final ModerationLogService queue;
    private final ModerationVerdictService verdicts;

    @GetMapping("/queue")
    public QueuePage queue(@RequestParam(defaultValue = "0") int page) {
        var sort = JpaSort.unsafe(Sort.Direction.DESC, "COALESCE(gv.createdAt, da.createdAt, r.createdAt)")
                .and(Sort.by(Sort.Direction.DESC, "id"));
        var result = queue.getModerationItems(null, null, "pending", null,
                PageRequest.of(PageLimits.page(page), 20, sort));
        return new QueuePage(result.getContent(), result.hasNext());
    }

    @GetMapping("/queue/{id}")
    public ModerationItem detail(@PathVariable Integer id) {
        return queue.getModerationItem(id);
    }

    @PostMapping("/queue/{id}/decision")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decision(@PathVariable Integer id, @RequestBody Decision request,
                         @AuthenticationPrincipal Account account) {
        if (request.approved() == null) throw new IllegalArgumentException("Укажите решение по заявке");
        verdicts.decideDeveloperApplication(id, request.approved(), request.reason(), account.email());
    }

    public record QueuePage(List<ModerationItem> items, boolean hasNext) {}
    public record Decision(Boolean approved, String reason) {}
}
