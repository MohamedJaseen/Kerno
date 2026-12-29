import pypdfium2 as pdfium
import pytesseract

from nexamind_shared.contracts import ProviderFailure


class Tesseract:
    def read(self, page: pdfium.PdfPage) -> str:
        scale = min(2.5, 2300 / max(page.get_size()))
        bitmap = page.render(scale=scale)
        try:
            return pytesseract.image_to_string(bitmap.to_pil(), timeout=15)
        except (OSError, RuntimeError) as exc:
            raise ProviderFailure("OCR failed") from exc
        finally:
            bitmap.close()
