package ru.vlsu.myng.utils;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionCountersTest {

    @Test
    void markFirstTime_CountsEachGameOncePerSession() {
        MockHttpSession session = new MockHttpSession();

        assertTrue(SessionCounters.markFirstTime(session, SessionCounters.VIEWED_GAMES, 1));
        assertFalse(SessionCounters.markFirstTime(session, SessionCounters.VIEWED_GAMES, 1),
                "Повторный просмотр той же игры в той же сессии не засчитывается");

        assertTrue(SessionCounters.markFirstTime(session, SessionCounters.VIEWED_GAMES, 2),
                "Другая игра засчитывается отдельно");
    }

    @Test
    void markFirstTime_ViewsAndLaunchesAreCountedSeparately() {
        MockHttpSession session = new MockHttpSession();

        assertTrue(SessionCounters.markFirstTime(session, SessionCounters.VIEWED_GAMES, 1));
        assertTrue(SessionCounters.markFirstTime(session, SessionCounters.LAUNCHED_GAMES, 1),
                "Просмотр страницы не мешает засчитать запуск");
    }

    @Test
    void markFirstTime_NewSessionCountsAgain() {
        assertTrue(SessionCounters.markFirstTime(new MockHttpSession(), SessionCounters.VIEWED_GAMES, 1));
        assertTrue(SessionCounters.markFirstTime(new MockHttpSession(), SessionCounters.VIEWED_GAMES, 1));
    }
}
