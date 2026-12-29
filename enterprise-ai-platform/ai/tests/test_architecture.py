import ast
from pathlib import Path
import sys
import unittest


class ArchitectureTest(unittest.TestCase):
    def test_provider_independent_modules_only_import_core_or_standard_library(self):
        root = Path(__file__).resolve().parents[1] / "nexa"
        core = {"contracts", "answering", "retrieval", "generation", "citations", "prompts", "chunking", "ingestion"}
        for module in core:
            tree = ast.parse((root / f"{module}.py").read_text(encoding="utf8"))
            for node in ast.walk(tree):
                if isinstance(node, ast.ImportFrom):
                    if node.level:
                        self.assertIn(node.module, core, module)
                    else:
                        self.assertIn(node.module.split(".")[0], sys.stdlib_module_names, module)
                elif isinstance(node, ast.Import):
                    for name in node.names:
                        self.assertIn(name.name.split(".")[0], sys.stdlib_module_names, module)
