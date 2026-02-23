import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public class Tema1 {
	public static void main(String[] args) throws Exception {
		int P = Integer.parseInt(args[0]);
		String articles_links = args[1];
		String input = args[2];
		int nrOfArticles;
		int nrOfInputs;
		CyclicBarrier barrier = new  CyclicBarrier(P);

		ArrayList<String> qInputs = new ArrayList<>();
		List<String> qArticles = new ArrayList<>();
		List<String> categories = new ArrayList<>();
		List<String> languages = new ArrayList<>();
		List<String> linking_words = new ArrayList<>();

		try (BufferedReader br = new BufferedReader(new FileReader(articles_links))) {
			nrOfArticles = Integer.parseInt(br.readLine());
			String line;
			while ((line = br.readLine()) != null) {
				qArticles.add(line);
			}
		}

		try (BufferedReader br = new BufferedReader(new FileReader(input))) {
			nrOfInputs = Integer.parseInt(br.readLine());
			String line;

			while ((line = br.readLine()) != null) {
				qInputs.add(line);
			}
		}

		{
			File parentDir = new File(input).getParentFile();
			while (!qInputs.isEmpty()) {
				String elem = qInputs.removeFirst();
				File f = new File(parentDir, elem);
				String name = f.getName();

				if (name.contains("language")) {
					try (BufferedReader br = new BufferedReader(new FileReader(f))) {
						int nr = Integer.parseInt(br.readLine());
						String line;
						while ((line = br.readLine()) != null) {
							languages.add(line);
						}
					}
				} else if (name.contains("linking")) {
					try (BufferedReader br = new BufferedReader(new FileReader(f))) {
						int nr = Integer.parseInt(br.readLine());
						String line;
						while ((line = br.readLine()) != null) {
							linking_words.add(line);
						}
					}
				} else if (name.contains("categorie")) {
					try (BufferedReader br = new BufferedReader(new FileReader(f))) {
						int nr = Integer.parseInt(br.readLine());
						String line;
						while ((line = br.readLine()) != null) {
							String nameCtg = line.replaceAll(",", "").replaceAll("\\s+", "_");
							categories.add(nameCtg);
						}
					}
				}
			}
		}

		File parentDir = new File(articles_links).getParentFile();
		Thread[] threads = new Thread[P];

		for (int i = 0; i < P; i++) {
			threads[i] = new MyThread(i, P, qArticles, categories, languages,
					linking_words, parentDir, barrier);
			threads[i].start();
		}

		for (int i = 0; i < P; i++) {
			try {
				threads[i].join();
			} catch (Exception e) {
				e.printStackTrace();
			}
		}
	}
}
