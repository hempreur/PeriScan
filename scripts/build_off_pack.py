#!/usr/bin/env python3
"""
Construit le pack de référence « Open Food Facts – France – produits frais » pour PeriScanG20.

Source : export CSV quotidien d'Open Food Facts (licence ODbL, https://world.openfoodfacts.org/data).
Sortie : TSV compressé (gtin, nom, marque, quantité, catégorie) — un seul produit par code-barres
(doublons supprimés après normalisation GTIN), plus un manifeste JSON (version, nombre, sha256).
"""
import duckdb, hashlib, json, sys, datetime, os

SRC = sys.argv[1] if len(sys.argv) > 1 else "off.csv.gz"
OUT = sys.argv[2] if len(sys.argv) > 2 else "off-fr-frais.tsv.gz"

# Catégories périssables (balises Open Food Facts).
PERISHABLE = [
    "dairies", "cheeses", "yogurts", "fermented-milk-products", "creams", "butters", "dairy-desserts",
    "fresh-cheeses", "milks", "meats", "poultries", "prepared-meats", "hams", "sausages", "bacon", "pates",
    "fishes", "seafood", "smoked-fishes", "surimi", "meals", "prepared-salads", "salads", "sandwiches",
    "fresh-pastas", "filled-pastas", "eggs", "pizzas", "quiches", "savory-pies", "fresh-foods",
    "refrigerated-foods", "chilled-desserts", "fresh-fruit-juices", "tofu", "deli", "terrines", "rillettes",
    "doughs", "pastry-doughs", "crepes", "fresh-vegetables", "fresh-fruits", "fresh-herbs", "sprouts",
]
pattern = "en:(" + "|".join(PERISHABLE) + ")(,|$)"

con = duckdb.connect()
con.execute("SET memory_limit='5GB'")
con.execute("SET preserve_insertion_order=false")
cols = [r[0] for r in con.execute(
    f"SELECT * FROM read_csv('{SRC}', delim='\\t', header=true, quote='', escape='', all_varchar=true, ignore_errors=true, max_line_size=10000000) LIMIT 0"
).description]
print("colonnes disponibles :", len(cols))
def col(name, fallback="NULL"):
    return f'"{name}"' if name in cols else fallback
name_expr = f"coalesce(nullif(trim({col('product_name')}),''), nullif(trim({col('generic_name')}),''))"
cat_expr = col("main_category_fr", col("main_category_en", col("main_category")))

con.execute(f"""
CREATE TABLE p AS
WITH raw AS (
  SELECT regexp_replace(coalesce(code,''), '[^0-9]', '', 'g') AS c,
         {name_expr} AS name,
         nullif(trim(split_part({col('brands')}, ',', 1)),'') AS brand,
         nullif(trim({col('quantity')}),'') AS quantity,
         nullif(regexp_replace(coalesce({cat_expr},''), '^[a-z]{{2}}:', ''),'') AS category,
         coalesce({col('countries_tags')},'') AS countries,
         coalesce({col('categories_tags')},'') AS cats,
         try_cast({col('completeness','0')} AS DOUBLE) AS completeness
  FROM read_csv('{SRC}', delim='\\t', header=true, quote='', escape='', all_varchar=true, ignore_errors=true, max_line_size=10000000)
),
norm AS (
  SELECT CASE
           WHEN length(c) IN (8, 13) THEN c
           WHEN length(c) = 12 THEN '0' || c
           WHEN length(c) = 14 AND c LIKE '0%' THEN substr(c, 2)
           ELSE NULL END AS gtin,
         name, brand, quantity, category, completeness
  FROM raw
  WHERE countries LIKE '%en:france%' AND regexp_matches(cats, '{pattern}') AND name IS NOT NULL
)
SELECT gtin,
       regexp_replace(name, '[\\t\\r\\n]+', ' ', 'g') AS name,
       regexp_replace(coalesce(brand,''), '[\\t\\r\\n]+', ' ', 'g') AS brand,
       regexp_replace(coalesce(quantity,''), '[\\t\\r\\n]+', ' ', 'g') AS quantity,
       regexp_replace(coalesce(category,''), '[\\t\\r\\n]+', ' ', 'g') AS category
FROM norm
WHERE gtin IS NOT NULL
QUALIFY row_number() OVER (PARTITION BY gtin ORDER BY coalesce(completeness,0) DESC, length(name) DESC) = 1
""")
count = con.execute("SELECT count(*) FROM p").fetchone()[0]
print("produits (France, frais, sans doublon) :", count)
con.execute(f"COPY (SELECT * FROM p ORDER BY gtin) TO '{OUT}' (FORMAT CSV, DELIMITER '\\t', HEADER true, QUOTE '', ESCAPE '', COMPRESSION gzip)")
sha = hashlib.sha256(open(OUT, "rb").read()).hexdigest()
manifest = {
    "source": "OPEN_FOOD_FACTS",
    "label": "Open Food Facts – France – produits frais",
    "license": "ODbL 1.0 – © contributeurs Open Food Facts",
    "version": datetime.date.today().isoformat(),
    "count": count,
    "file": os.path.basename(OUT),
    "bytes": os.path.getsize(OUT),
    "sha256": sha,
}
json.dump(manifest, open("manifest.json", "w"), ensure_ascii=False, indent=2)
print(json.dumps(manifest, ensure_ascii=False, indent=2))
