In documentul pdf este o analiza ampla a ceea ce explic mai jos.

## 🔹 Descriere scurtă

- Programul citește articole din fișiere și le organizează în seturi pentru procesare.
- **Împărțirea muncii între thread-uri**:
  - Thread-urile procesează articolele în mod egal pentru a reduce timpul total de execuție.
  - Fiecare thread filtrează articolele nevalide și le sortează după categorie și limbă.
  - Niciun thread nu asteapta dupa altul si nici nu stau idle datorita variabilelor atomice boolene care permit executia unei bucati de cod imediat dupa ce un thread ajunge in acea sectiune (un thread face sortare in timp ce altul poate afisa intr-un fisier independent).
  - Rezultatele finale sunt scrise în fișiere dedicate în mod **thread-safe**.
- **Structuri de date folosite**:
  - `ConcurrentHashMap`, `ConcurrentLinkedQueue` pentru sincronizare minimă și eficiență ridicată.
  - Seturi pentru cuvinte unice, map-uri pentru autori și categorii.

---
