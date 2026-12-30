import ast
from importlib.util import find_spec
from pathlib import Path
import sys
import unittest


class ArchitectureTest(unittest.TestCase):
    def test_provider_independent_modules_only_import_core_or_standard_library(self):
        core = {"nexamind_shared.contracts", "app.application.answering", "app.application.processing",
                "app.retrieval.strategies", "app.application.search",
                "app.generation.providers", "app.citations.validation", "app.generation.prompts",
                "app.reranking.hybrid", "app.domain.passage", "nexamind_shared.pages",
                "nexamind_shared.chunking", "ingestion.application.processor"}
        for module in core:
            tree = ast.parse(Path(find_spec(module).origin).read_text(encoding="utf8"))
            for node in ast.walk(tree):
                if isinstance(node, ast.ImportFrom):
                    if node.module.split(".")[0] not in sys.stdlib_module_names:
                        self.assertIn(node.module, core, module)
                elif isinstance(node, ast.Import):
                    for name in node.names:
                        self.assertIn(name.name.split(".")[0], sys.stdlib_module_names, module)
