# Privacy

Vinarium is a local-first Android app. Your cellar data (inventory, tasting
journal, label and tasting photos) is stored in the app's private storage and
Android backup is disabled. There are no ads, no analytics, no tracking and
no crash reporting.

## Network use

The app makes no network request on its own. Two optional features only run
after an explicit action from you:

- **Optional Nextcloud sync** (configured by you): links the app to your own
  Nextcloud server running the Vinarium app. See the settings screen for
  details; credentials stay in private preferences and are never logged.
- **Optional online barcode lookup (Open Food Facts)**: when a scanned or
  entered barcode is not found in your cellar, the "Unknown code" dialog
  offers a **Search online** button. Only when you press it, the barcode
  (EAN/UPC digits) is sent over HTTPS to `world.openfoodfacts.org`. Nothing
  else is sent: no account, no cellar data, no device identifier. As with any
  HTTPS request, the service sees your IP address. No lookup happens
  automatically while scanning, and you can always enter the wine details
  manually instead.

If a product is found, you can optionally choose **Use the Open Food Facts
photo** to download its front label image over HTTPS and store it locally.
Open Food Facts photos are published under the CC BY-SA 3.0 licence; the
attribution is shown in the app and on this page.

## Coverage and accuracy

Open Food Facts is a collaborative database with limited coverage: it mostly
contains supermarket and packaged brands, while many small wineries,
domaines and older vintages are missing. When a product is found, Vinarium
only prefills the product name, the first brand (as producer) and a colour
suggested from the categories. It never invents grape varieties, appellation,
alcohol content or other cellar fields; those remain for you to fill or edit.
