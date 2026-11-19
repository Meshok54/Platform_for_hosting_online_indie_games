package  ru.vlsu.myng.controllers;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import ru.vlsu.myng.entities.GameVersion;
import jakarta.servlet.http.HttpSession;
import ru.vlsu.myng.utils.SessionCounters;
import ru.vlsu.myng.services.GameService;
import ru.vlsu.myng.services.GameVersionService;

@Controller
@RequiredArgsConstructor
public class RunningGameController {
    private final GameVersionService gameVersionService;
    private final GameService gameService;

    @GetMapping("/running-game/{versionId}")
    public String runningGamePage(@PathVariable Integer versionId, Model model, HttpSession session) {

        GameVersion version = gameVersionService.getApprovedGameVersion(versionId);
        String entryPoint = gameVersionService.resolveEntryPoint(version);

        // один запуск игры на браузерную сессию (независимо от выбранной версии)
        Integer gameId = version.getGame().getId();
        if (SessionCounters.markFirstTime(session, SessionCounters.LAUNCHED_GAMES, gameId)) {
            gameService.incrementGameTotalLaunches(gameId);
        }

        model.addAttribute("version", version);
        model.addAttribute("game", version.getGame());
        model.addAttribute("entryPoint", entryPoint);

        return "running_game";
    }
}