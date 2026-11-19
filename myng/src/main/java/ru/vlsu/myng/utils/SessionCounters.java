package ru.vlsu.myng.utils;

import jakarta.servlet.http.HttpSession;
import org.springframework.web.util.WebUtils;

import java.util.HashSet;
import java.util.Set;

/**
 * Учёт событий «один раз за браузерную сессию» для счётчиков игры.
 *
 * <p>
 * Чтобы обновление страницы не накручивало просмотры и запуски,
 * в сессии хранится набор id игр, для которых событие уже засчитано.
 * Новая сессия (другой браузер, вход после закрытия браузера, истечение сессии)
 * засчитывает событие заново.
 * </p>
 */
public final class SessionCounters {

    /** Игры, просмотр страницы которых уже засчитан в этой сессии. */
    public static final String VIEWED_GAMES = "myng.viewedGames";

    /** Игры, запуск которых уже засчитан в этой сессии. */
    public static final String LAUNCHED_GAMES = "myng.launchedGames";

    private SessionCounters() {
    }

    /**
     * Отмечает событие для игры в сессии.
     *
     * @param session сессия пользователя.
     * @param key     вид события: {@link #VIEWED_GAMES} или {@link #LAUNCHED_GAMES}.
     * @param gameId  идентификатор игры.
     *
     * @return {@code true}, если в этой сессии событие для игры происходит впервые
     *         и его нужно засчитать; {@code false}, если оно уже было засчитано.
     */
    @SuppressWarnings("unchecked")
    public static boolean markFirstTime(HttpSession session, String key, Integer gameId) {
        // защита от гонки, если одна сессия открыла страницу в нескольких вкладках одновременно
        synchronized (WebUtils.getSessionMutex(session)) {
            Set<Integer> gameIds = (Set<Integer>) session.getAttribute(key);

            if (gameIds == null) {
                gameIds = new HashSet<>();
            }

            boolean firstTime = gameIds.add(gameId);

            // setAttribute заново, чтобы изменение сохранилось и при хранении сессий вне памяти
            session.setAttribute(key, gameIds);

            return firstTime;
        }
    }
}
