# The interface's words, in English, keyed by a stable id.
# This one table makes the English inside the source (Words.java, from Words.tmpl)
# and the empty template a new language starts from (modules/template.txt).
# Every language module in modules/ is filled by hand against that template;
# this script says which keys a module still lacks.
import os
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)

W = [
 ('search_hint', 'search'),
 ('all', 'all'),
 ('src_site', ''),
 ('src_board', ''),
 ('src_small', ''),
 ('src_blog', 'blogs'),
 ('reading', 'reading the sources'),
 ('read_at', 'read {t}'),
 ('silent', 'silent: {s}'),
 ('first_read', 'reading the sources for the first time'),
 ('stream_empty', 'nothing gathered yet; the round button reads every source'),
 ('talk_n', '{n} in talk'),
 ('kept', 'kept'),
 ('searching', 'searching'),
 ('found_n', 'found: {n}'),
 ('found_none', 'nothing found here or at the sources that search'),
 ('opening', 'opening the page'),
 ('no_words', 'no words found on the page'),
 ('not_read', 'the piece did not read here: {why}'),
 ('in_browser', 'in the browser'),
 ('picture', 'a picture'),
 ('keep', 'keep'),
 ('unkeep', 'take off the shelf'),
 ('translate', 'translation'),
 ('talk', 'talk'),
 ('copy', 'copy'),
 ('save_as', 'save'),
 ('share', 'share'),
 ('to_journal', 'to the journal'),
 ('follow_site', 'follow the site'),
 ('unkept', 'taken off the shelf'),
 ('kept_now', 'kept on the shelf'),
 ('nothing_opens', 'nothing on the phone opens this'),
 ('copy_link', 'copy the link'),
 ('copy_text', 'copy the text'),
 ('copied', 'copied'),
 ('not_yet_read', 'the piece is not read yet'),
 ('saving', 'saving'),
 ('saved', 'saved'),
 ('not_saved', 'not made: {why}'),
 ('making', 'making the file'),
 ('no_journal', 'the journal is not on the phone, or takes nothing yet'),
 ('looking_list', "looking for the site's list"),
 ('no_list', 'this site keeps no list that could be found'),
 ('list_there', 'already followed'),
 ('list_added', 'followed: {name}'),
 ('read_here', 'read here'),
 ('share_link', 'share the link'),
 ('shelf', 'shelf'),
 ('shelf_what', 'pieces kept with their whole text, readable without the network'),
 ('shelf_empty', 'nothing kept yet'),
 ('settings', 'settings'),
 ('sources', 'sources'),
 ('site_lists', "the site's lists"),
 ('remove', 'remove'),
 ('add_list', 'add a list'),
 ('site_list_hint', "a list's address"),
 ('blogs', 'blogs'),
 ('blogs_none', "none yet: a site's address finds its list by itself"),
 ('add_blog', 'add a site'),
 ('blog_hint', "a site's address"),
 ('import_lists', 'bring the lists from another reader (OPML)'),
 ('imported', 'new lists: {n} of {m}'),
 ('import_none', 'no lists found in the file'),
 ('original', 'as written'),
 ('glossed_note', 'translated here; a touch on a paragraph shows it as written'),
 ('web_through', 'the page through the translator'),
 ('mt_title', 'translation on the phone'),
 ('mt_what', 'English into Russian without the network. The model, {mb} MB, is fetched once and stays on the phone.'),
 ('mt_fetch', 'fetch the model, {mb} MB'),
 ('mt_fetching', 'fetching the model: {p}%'),
 ('mt_ready', 'the model is on the phone'),
 ('mt_failed', 'the model did not come: {why}'),
 ('mt_net', 'through the network'),
 ('mt_phone', 'on the phone'),
 ('mt_fallback', 'when the network translator is silent, the phone takes over by itself'),
 ('mt_remove', 'take the model off the phone'),
 ('catalog', 'catalogue of lists'),
 ('catalog_open', 'catalogue of lists'),
 ('catalog_what', '{r} rubrics, {n} lists: topics, countries, cities, gathered by a community of readers'),
 ('catalog_filter', 'find a rubric: a topic, a country, a language'),
 ('catalog_mine', 'already read'),
 ('catalog_core', 'main topics'),
 ('catalog_rest', 'topics, countries and cities'),
 ('catalog_none', 'no rubric by these words'),
 ('catalog_line', '{lang} · {n} lists'),
 ('catalog_on', '{k} read'),
 ('rubric_all_on', 'take all {n}'),
 ('rubric_all_off', 'let all {n} go'),
 ('rubric_add', 'take'),
 ('rubric_how', 'A list taken goes to the blogs, under this rubric as its topic; it is read from the next refresh.'),
 ('rubric_net', 'Translated through the network, from any language.'),
 ('rubric_phone', 'Translated on the phone.'),
 ('rubric_phone_through', 'Translated on the phone, through English.'),
 ('rubric_phone_get', 'On the phone it needs {lang}: fetch it in the settings, under other languages.'),
 ('rubric_phone_none', 'There is no model for {lang} to run on the phone; the translation through the network takes it.'),
 ('cat_ai', 'AI'),
 ('cat_asia', 'Asia'),
 ('cat_autos', 'Cars'),
 ('cat_bay', 'San Francisco Bay'),
 ('cat_books', 'Books'),
 ('cat_business', 'Business'),
 ('cat_celebs_and_movies', 'Celebrities and films'),
 ('cat_culture', 'Culture'),
 ('cat_design', 'Design'),
 ('cat_food', 'Food'),
 ('cat_freedom_from_accounts', 'Free of accounts'),
 ('cat_gaming', 'Games'),
 ('cat_guns', 'Guns'),
 ('cat_linux', 'Linux'),
 ('cat_middle_east', 'Middle East'),
 ('cat_music', 'Music'),
 ('cat_podcasts', 'Podcasts'),
 ('cat_science', 'Science'),
 ('cat_sports', 'Sports'),
 ('cat_technology', 'Technology'),
 ('cat_travel', 'Travel'),
 ('cat_usa', 'USA'),
 ('cat_web_comics', 'Web comics'),
 ('cat_world', 'World'),
 ('open_with', 'open with…'),
 ('links_title', 'links in the piece · {n}'),
 ('link_repo', 'repository · {host}'),
 ('card_turned', 'translated'),
 ('sets', 'sets'),
 ('set_own', 'my lists'),
 ('sets_what', 'Look through lists without taking them: every rubric in a language, or one topic. Switching back to your own lists costs nothing; a set held long on its capsule leaves the row.'),
 ('sets_languages', 'languages'),
 ('sets_more', 'Any rubric of the catalogue, a country or a city among them, can be looked through from its own page.'),
 ('set_line', '{n} lists of {all} read'),
 ('set_no_model', 'no model on the phone for {lang}'),
 ('set_take', 'take these {n} lists as my own'),
 ('set_taken', 'taken: they go with your own lists from the next refresh'),
 ('rubric_look', 'look through, not taking'),
 ('not_site', 'not the site\'s own list: it goes to the blogs'),
 ('topic_other', 'other blogs'),
 ('topic_set', 'put this blog under a topic'),
 ('topic_is', 'topic: {t}'),
 ('topic_new', 'a new topic'),
 ('topic_hint', 'the name of the topic'),
 ('topic_none', 'under no topic'),
 ('pictures', 'pictures'),
 ('pictures_on', 'pictures on cards'),
 ('pictures_page', 'ask the page when the list has none'),
 ('pictures_how', 'A picture comes from the list itself; when the list names none, the head of the article is read for it, once for each article.'),
 ('mt_langs', 'other languages'),
 ('mt_langs_what', 'Into Russian through English: two models in turn. Each language is fetched on its own; fine shades may thin out on the way.'),
 ('mt_langs_wait', 'the list of languages is on its way'),
 ('mt_lang_fetch', '{lang}, {mb} MB'),
 ('mt_lang_fetching', 'fetching {lang}: {p}%'),
 ('mt_lang_ready', '{lang} is on the phone'),
 ('mt_lang_hold', 'held, {lang} comes off the phone'),
 ('mt_lang_removed', '{lang} is off the phone'),
 ('mt_busy', 'another model is being fetched; a moment'),
 ('turn_title', 'translation'),
 ('turn_where_phone', 'on the phone, without the network'),
 ('turn_where_net', 'through the network'),
 ('turn_hint', 'a text in any language, or a link'),
 ('turn_go', 'translate'),
 ('turn_paste', 'paste'),
 ('turn_clear', 'clear'),
 ('turn_open', 'open as a piece'),
 ('turn_copy', 'copy the translation'),
 ('turn_share', 'share the translation'),
 ('turn_waiting', 'translating'),
 ('turn_same', 'already in the language of the translation'),
 ('turn_missing', 'some paragraphs did not come back; translate tries them again'),
 ('turn_empty', 'Paste or type a text above. From any application, share a text to Magpie, or choose words and pick Magpie in the menu over them.'),
 ('turn_open_app', 'open the translator'),
 ('turn_how', 'held, the language mark above the stream opens it too'),
 ('turn_auto', 'by itself'),
 ('turn_found', 'written in {lang}'),
 ('turn_through', 'through English'),
 ('turn_unmet', 'The phone has no model for {lang} yet.'),
 ('turn_get', 'fetch {lang}, {mb} MB'),
 ('turn_unmet_none', 'There is no model for {lang} to run on the phone; through the network it translates.'),
 ('actions', 'what can be done with a piece'),
 ('actions_pills', 'capsules'),
 ('actions_ring', 'Magpie'),
 ('actions_ring_how', 'Magpie: a ring around the finger, opened by the spark beside the date, or by holding the round button and sliding onto a slice'),
 ('web_translated', 'translated; touch for the original'),
 ('web_original', 'the original; touch for the translation'),
 ('translate_into', 'translation into'),
 ('gloss', 'translate the cards'),
 ('gloss_on', 'titles translated'),
 ('gloss_off', 'titles as written'),
 ('gloss_how', 'titles and the words under them are translated on the cards; the mark beside the shelf turns it off and on'),
 ('change', 'change'),
 ('into_hint', 'a language, two letters: ru, en, fi'),
 ('journal', 'journal'),
 ('journal_open', 'open the journal'),
 ('journal_what', 'what the application did, to send when something goes wrong'),
 ('journal_copy', 'copy the journal'),
 ('not_address', 'no address in what was shared'),
 ('scale_where', '{i} of {n}'),
 ('ago_now', 'just now'),
 ('ago_min', '{n} min ago'),
 ('ago_hour', '{n} h ago'),
 ('ago_day', '{n} d ago'),
]

ids = [w[0] for w in W]
assert len(ids) == len(set(ids))


def jq(s):
    return '"' + s.replace('\\', '\\\\').replace('"', '\\"') + '"'


def rows(items):
    out, line = [], "       "
    for it in items:
        piece = " " + it + ","
        if len(line) + len(piece) > 98:
            out.append(line)
            line = "       "
        line += piece
    out.append(line)
    return "\n".join(out)


java = open(os.path.join(HERE, 'Words.tmpl')).read()
java = java.replace('@@IDS@@', rows([jq(i) for i in ids]))
java = java.replace('@@EN@@', "\n".join("        " + jq(w[1]) + "," for w in W))
open(os.path.join(ROOT, 'src/io/github/shumtugle/magpie/Words.java'), 'w').write(java)

head = "# a language for this application\n# fill the empty lines and load the file back\n\n"
template = head + "module untitled\n\n" + "".join("# %s\n%s\t\n\n" % (e, k) for k, e in W)
open(os.path.join(ROOT, 'modules/template.txt'), 'w').write(template)

for name in sorted(os.listdir(os.path.join(ROOT, 'modules'))):
    if not name.endswith('.txt') or name == 'template.txt':
        continue
    have = set()
    for line in open(os.path.join(ROOT, 'modules', name), encoding='utf-8'):
        if '\t' in line and not line.startswith('#'):
            key, value = line.rstrip('\n').split('\t', 1)
            if value.strip():
                have.add(key.strip())
    missing = [i for i in ids if i not in have]
    print("%s: %d of %d%s" % (name, len(ids) - len(missing), len(ids),
                              "" if not missing else ", missing " + " ".join(missing)))
