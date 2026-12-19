package ru.newsoverlay.app;
import java.util.*;

final class Catalog {
    static final class Source {
        final String id, name, category, feed, home;
        Source(String id, String name, String category, String feed, String home) {
            this.id=id; this.name=name; this.category=category; this.feed=feed; this.home=home;
        }
    }
    static final List<Source> SOURCES = Arrays.asList(
        new Source("ria","РИА Новости","Главное","https://ria.ru/export/rss2/archive/index.xml","https://ria.ru"),
        new Source("tass","ТАСС","Главное","https://tass.ru/rss/v2.xml","https://tass.ru"),
        new Source("interfax","Интерфакс","Главное","https://www.interfax.ru/rss.asp","https://www.interfax.ru"),
        new Source("lenta","Лента.ру","Главное","https://lenta.ru/rss/news","https://lenta.ru"),
        new Source("iz","Известия","Главное","https://iz.ru/xml/rss/all.xml","https://iz.ru"),
        new Source("gazeta","Газета.Ru","Главное","https://www.gazeta.ru/export/rss/first.xml","https://www.gazeta.ru"),
        new Source("rbc","РБК","Экономика","https://rssexport.rbc.ru/rbcnews/news/30/full.rss","https://www.rbc.ru"),
        new Source("kom","Коммерсантъ","Экономика","https://www.kommersant.ru/RSS/news.xml","https://www.kommersant.ru"),
        new Source("ved","Ведомости","Экономика","https://www.vedomosti.ru/rss/news","https://www.vedomosti.ru"),
        new Source("champ","Чемпионат","Спорт","https://www.championat.com/rss/news/","https://www.championat.com"),
        new Source("se","Спорт-Экспресс","Спорт","https://www.sport-express.ru/services/materials/news/se/","https://www.sport-express.ru"),
        new Source("sports","Sports.ru","Спорт","https://www.sports.ru/rss/topnews.xml","https://www.sports.ru"),
        new Source("3d","3DNews","Технологии","https://3dnews.ru/news/rss/","https://3dnews.ru"),
        new Source("habr","Хабр","Технологии","https://habr.com/ru/rss/news/?fl=ru","https://habr.com"),
        new Source("n1","N+1","Наука","https://nplus1.ru/rss","https://nplus1.ru"),
        new Source("naked","Naked Science","Наука","https://naked-science.ru/feed/","https://naked-science.ru"),
        new Source("elem","Элементы","Наука","https://elementy.ru/rss/news","https://elementy.ru"),
        new Source("kp","Кинопоиск","Кино и культура","https://www.kinopoisk.ru/news.rss","https://www.kinopoisk.ru"),
        new Source("film","Film.ru","Кино и культура","https://www.film.ru/rss.xml","https://www.film.ru"),
        new Source("kino","КиноНовости","Кино и культура","https://www.kinonews.ru/rss/","https://www.kinonews.ru")
    );
    static final Set<String> DEFAULTS = new HashSet<>(Arrays.asList("ria","tass","rbc","3d"));
}
