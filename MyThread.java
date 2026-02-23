import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

@JsonIgnoreProperties(ignoreUnknown = true)
public class MyThread extends Thread {
	int thread_id;
	CyclicBarrier barrier;
	List<String> categories;
	List<String> languages;
	List<String> linking_words;

	File parentDir;
	List<Article> articles = new ArrayList<>();
	List<String> qArticles;
	int P;

	//----------------------------------- variabile pentru reports.txt
	public static int topWord_nr;
	public static String topWord;
	public static String topAuthor;
	public static int topAuthor_nr;
	public static String firstLanguageName;
	public static int firstLanguage_nr;
	public static String firstCategoryName;
	public static int firstCategory_nr;
	public static Map.Entry<String, String> firstElem;
	public static int nrUniqueArticles;

	public static AtomicBoolean printBoolWords = new AtomicBoolean(true);
	public static AtomicBoolean printBoolArticles = new AtomicBoolean(true);
	public static AtomicBoolean sortBoolReports = new AtomicBoolean(true);
	public static ConcurrentHashMap<String, Integer> mapDuplicates = new ConcurrentHashMap<>();
	public static ConcurrentLinkedQueue<String> keysLangCtg = new ConcurrentLinkedQueue<>();
	public static ConcurrentHashMap<String, Integer> mapLinkingWords = new ConcurrentHashMap<>();
	public static ConcurrentHashMap<String, List<String>> mapCtgLang = new ConcurrentHashMap<>();
	public static AtomicInteger nrDuplicates = new AtomicInteger(0);
	public static ConcurrentHashMap<String, Integer> mapAuthorArticles = new ConcurrentHashMap<>();
	public static ConcurrentHashMap<String, String> mapID_Url = new ConcurrentHashMap<>();
	public static ConcurrentHashMap<String, String> mapID_Pub = new ConcurrentHashMap<>();

	public MyThread(int thread_id, int P, List<String> qArticles, List<String> categories,
					List<String> languages, List<String> linkingWords, File parentDir, CyclicBarrier barrier) {
		this.thread_id = thread_id;
		this.parentDir = parentDir;
		this.barrier = barrier;
		this.qArticles = qArticles;
		this.categories = categories;
		this.languages = languages;
		this.linking_words = linkingWords;
		this.P = P;
	}

	public void run() {
		int start = thread_id * qArticles.size() / P;
		int end = (thread_id + 1) * qArticles.size() / P;
		ObjectMapper mapper = new ObjectMapper();

		for (int i = start; i < end; i++) {
			File jsonFile = new File(parentDir, qArticles.get(i));

			try (JsonParser parser = mapper.getFactory().createParser(jsonFile)) {
				parser.nextToken();

				while (parser.nextToken() != JsonToken.END_ARRAY) {
					Article a;
					JsonNode node = parser.readValueAsTree();
					ArrayList<String> categories = getJsonCategories(node);
					//astfel nu va fi necesar sa salvez textul daca limba != english
					if (node.get("language").asText().equals("english")) {
						a = new Article(node.get("uuid").asText(), node.get("title").asText(), node.get("author").asText(),
								node.get("url").asText(), node.get("text").asText(), node.get("published").asText(),
								node.get("language").asText(), categories);
					} else {
						a = new Article(node.get("uuid").asText(), node.get("title").asText(), node.get("author").asText(),
								node.get("url").asText(), "", node.get("published").asText(),
								node.get("language").asText(), categories);
					}

					mapDuplicates.merge(a.uuid, 1, Integer::sum);
					mapDuplicates.merge(a.title, 1, Integer::sum);

					if (mapDuplicates.get(a.uuid) != 1 || mapDuplicates.get(a.title) != 1) {
						nrDuplicates.incrementAndGet();
						continue;
					}

					if (!languages.contains(a.language)) {
						continue;
					}

					articles.add(a);
				}
			} catch (IOException e) {
				throw new RuntimeException(e);
			}
		}

		//prima bariera pentru ca toate thread-urile sa vada elementele duplicat la faza urmatoare
		try {
			barrier.await();
		} catch (InterruptedException | BrokenBarrierException e) {
			throw new RuntimeException(e);
		}
		//faza de procesare: ~ 2 secunde secvential
		// ~1.2 -> 2 threads
		// 0.9 -> 4 threads
		for (Article a : articles) {
			if (mapDuplicates.get(a.uuid) != 1 || mapDuplicates.get(a.title) != 1) {
				nrDuplicates.incrementAndGet();
				continue;
			}

			boolean ok = true;
			//sport, sport, politics, trebuie inserat o data pentru sport (set asigura unicitate)
			Set<String> setLocalCtg = new HashSet<>();
			for (String ctg : a.categories) {
				String nameCtg = ctg.replaceAll(",", "").replaceAll("\\s+", "_");
				if (!categories.contains(nameCtg)) {
					ok = false;
					break;
				}

				if (setLocalCtg.add(nameCtg)) {
					mapCtgLang.compute(nameCtg, (k, v) -> {
						if (v == null) {
							v = new ArrayList<>();
							keysLangCtg.add(nameCtg);
						}
						v.add(a.uuid);
						return v;
					});
				}
			}

			if (!ok) {
				continue;
			}

			mapCtgLang.compute(a.language, (k, v) -> {
				if (v == null) {
					v = new ArrayList<>();
					keysLangCtg.add(a.language);
				}
				v.add(a.uuid);
				return v;});

			mapID_Pub.put(a.uuid, a.published);
			mapAuthorArticles.merge(a.author, 1, Integer::sum);
			mapID_Url.put(a.uuid, a.url);

			if (a.language.equals("english")) {
				String[] parts = a.text.toLowerCase().replaceAll("[^a-z\\s]", "").split("\\s+");
				Set<String> uniqWords = new HashSet<>(Arrays.asList(parts));

				for (String word : uniqWords) {
					if (!linking_words.contains(word) && !word.isBlank()) {
						mapLinkingWords.merge(word, 1, Integer::sum);
					}
				}
			}
		}

		try {
			barrier.await();
		} catch (InterruptedException | BrokenBarrierException e) {
			throw new RuntimeException(e);
		}
		// toata bucata asta de cod pana la bariera dureaza ~250 ms pe secvential
		// si in medie pe paralel ~180, unde: cel care face print_words ~180 ms
		// celelalte operatii de sort/afisare se executa in cam ~120, acest timp se imparte la P-1 thread-uri ramase
		if (printBoolWords.compareAndSet(true, false)) {
			// ~180 ms
			List<Map.Entry<String, Integer>> words = mapLinkingWords.entrySet()
					.stream()
					.sorted((e1, e2) -> {
						int cmp = Integer.compare(e2.getValue(), e1.getValue());
						if (cmp == 0) {
							return e1.getKey().compareTo(e2.getKey());
						}return cmp;}).toList();

			Map.Entry<String, Integer> topMap_word = words.getFirst();
			topWord = topMap_word.getKey();
			topWord_nr = topMap_word.getValue();

			printWords(words);
		}

		if (printBoolArticles.compareAndSet(true, false)) {
			//partea asta dureaza cu ~40-60 ms (test 1) mai mult pe paralel, ipoteza: map-ul e fragmentat dupa operatiile de put
			//acest timp nu conteaza ca e mai mare pe paralel atat timp cat se executa si alte operatii pe langa
			//overall print_words dureaza mai mult, deci faptul ca dureaza mai mult partea asta nu influenteaza
			List<Map.Entry<String, String>> sorted =
					mapID_Pub.entrySet()
							.stream().sorted(
									Comparator.comparing(Map.Entry<String, String>::getValue).reversed()
											.thenComparing(Map.Entry<String, String>::getKey)).toList();

			firstElem = sorted.get(0);
			nrUniqueArticles = sorted.size();

			printAllArticles(sorted);
		}

		if (sortBoolReports.compareAndSet(true, false)) {
			//sortarile dureaza ~10 ms (test 1)
			Optional<Map.Entry<String, List<String>>> topCtg =
					mapCtgLang.entrySet()
							.stream()
							.filter(e -> !languages.contains(e.getKey()))
							.max(
									Comparator.comparing((Map.Entry<String, List<String>> e) -> e.getValue().size())
											.thenComparing(Map.Entry::getKey));

			firstCategoryName = topCtg.get().getKey();
			firstCategory_nr = topCtg.get().getValue().size();

			Optional<Map.Entry<String, List<String>>> maxLang = mapCtgLang.entrySet()
					.stream()
					.filter(e -> languages.contains(e.getKey()))
					.max(
							Comparator.comparingInt((Map.Entry<String, List<String>> e) -> e.getValue().size())
									.thenComparing(Map.Entry::getKey, Comparator.reverseOrder()));

			firstLanguageName = maxLang.get().getKey();
			firstLanguage_nr = maxLang.get().getValue().size();

			Map.Entry<String, Integer> top1Author =
					mapAuthorArticles.entrySet().stream()
							.max((e1, e2) -> {
								int cmp = e1.getValue().compareTo(e2.getValue());
								if (cmp != 0) return cmp;
								return e2.getKey().compareTo(e1.getKey());
							})
							.orElse(null);

			topAuthor = top1Author.getKey();
			topAuthor_nr = top1Author.getValue();
		}

		String key; //60 ms - secv; 40 ms - par
		while ((key = keysLangCtg.poll()) != null) {
			if (languages.contains(key)) {
				printLanguages(key);
			} else {
				printCategories(key);
			}
		}

		try {
			barrier.await();
		} catch (InterruptedException | BrokenBarrierException e) {
			throw new RuntimeException(e);
		}

		if (thread_id == 0) {
			String firstIDctg = firstElem.getKey();
			String firstPublished = firstElem.getValue();
			String firstUrl = mapID_Url.get(firstIDctg);

			printReports(firstPublished, firstUrl);
		}
	}

	public void printCategories(String ctg) {
		List<String> list = mapCtgLang.get(ctg);
		Collections.sort(list);

		try (PrintWriter pw = new PrintWriter(new BufferedWriter(new FileWriter(ctg + ".txt")))) {
			for (String id : list) {
				pw.println(id);
			}
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}

	public void printAllArticles(List<Map.Entry<String, String>> sorted) {
		try (PrintWriter pw = new PrintWriter(new BufferedWriter(new FileWriter("all_articles.txt")))) {
			for (Map.Entry<String, String> entry : sorted) {
				pw.println(entry.getKey() + " " + entry.getValue());
			}
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}

	public void printLanguages(String lang) {
		List<String> list = mapCtgLang.get(lang);
		Collections.sort(list);

		try (PrintWriter pw = new PrintWriter(new BufferedWriter(new FileWriter(lang + ".txt")))) {
			for (String language : list) {
				pw.println(language);
			}
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}

	public void printWords(List<Map.Entry<String, Integer>> words) {
		try (PrintWriter pw = new PrintWriter(new BufferedWriter(new FileWriter("keywords_count.txt")))) {
			for (Map.Entry<String, Integer> entry : words) {
				pw.println(entry.getKey() + " " + entry.getValue());
			}
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}

	public void printReports(String firstPub, String firstUrl) {
		try (PrintWriter pw = new PrintWriter(new BufferedWriter(new FileWriter("reports.txt")))) {
			pw.println("duplicates_found - " + nrDuplicates.get());
			pw.println("unique_articles - " + nrUniqueArticles);
			pw.println("best_author - " + topAuthor + " " + topAuthor_nr);
			pw.println("top_language - " + firstLanguageName + " " + firstLanguage_nr);
			pw.println("top_category - " + firstCategoryName + " " + firstCategory_nr);
			pw.println("most_recent_article - " + firstPub + " " + firstUrl);
			pw.println("top_keyword_en - " + topWord + " " + topWord_nr);
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}

	private static ArrayList<String> getJsonCategories(JsonNode node) {
		ArrayList<String> list = new ArrayList<>();
		JsonNode arr = node.get("categories");

		if (arr != null && arr.isArray()) {
			for (JsonNode c : arr) {
				list.add(c.asText());
			}
		}
		return list;
	}

}