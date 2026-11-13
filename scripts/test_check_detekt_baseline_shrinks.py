import contextlib
import importlib.util
import io
import os
import subprocess
import tempfile
import unittest
from collections import Counter
from pathlib import Path

_spec = importlib.util.spec_from_file_location(
    "check_detekt_baseline_shrinks", Path(__file__).with_name("check-detekt-baseline-shrinks.py")
)
check = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(check)


def debt(old, new, old_sources=None, new_sources=None):
    old_src = (lambda f, c: old_sources.get(f, [])) if old_sources else (lambda f, c: [])
    new_src = (lambda f, c: new_sources.get(f, [])) if new_sources else (lambda f, c: [])
    return check.new_debt(Counter(old), Counter(new), old_src, new_src)


FUN_OLD = "LongMethod:PollenCard.kt$@OptIn(ExperimentalLayoutApi::class) @Composable fun PollenCard( measurement: PollenMeasurement, stats: PollenStats? = null )"
FUN_NEW = "LongMethod:PollenCard.kt$@OptIn(ExperimentalLayoutApi::class) @Composable fun PollenCard( measurement: PollenMeasurement, modifier: Modifier = Modifier, stats: PollenStats? = null )"


class SwapsPass(unittest.TestCase):
    def test_class_gaining_a_supertype(self):
        self.assertEqual(
            debt(["TooManyFunctions:DiaryDao.kt$DiaryDao : SymptomDao"],
                 ["TooManyFunctions:DiaryDao.kt$DiaryDao : SymptomDaoMedicationDao"]), [])

    def test_generic_class_gaining_a_supertype(self):
        self.assertEqual(
            debt(["LargeClass:Box.kt$Box&lt;T&gt;"], ["LargeClass:Box.kt$Box&lt;T&gt; : Holder&lt;T&gt;"]), [])

    def test_object_gaining_a_supertype(self):
        self.assertEqual(
            debt(["TooManyFunctions:DateUtils.kt$DateUtils"],
                 ["TooManyFunctions:DateUtils.kt$DateUtils : Clock"]), [])

    def test_top_level_function_gaining_a_parameter(self):
        self.assertEqual(debt([FUN_OLD], [FUN_NEW]), [])

    def test_generic_function_without_receiver(self):
        self.assertEqual(
            debt(["LongMethod:A.kt$fun &lt;T : (Int) -&gt; Unit&gt; foo(a: T)"],
                 ["LongMethod:A.kt$fun &lt;T : (Int) -&gt; Unit&gt; foo(a: T, b: Int)"]), [])

    def test_member_function_with_generics_and_receiver(self):
        self.assertEqual(
            debt(["LongMethod:Repo.kt$Repo$suspend fun &lt;T&gt; List&lt;T&gt;.merge(a: Int): Result&lt;T&gt;"],
                 ["LongMethod:Repo.kt$Repo$internal suspend fun &lt;T&gt; List&lt;T&gt;.merge(a: Int, b: Int): Result&lt;T&gt;"]), [])

    def test_receivers_with_spaces_or_function_types(self):
        for receiver in ["Map&lt;K, V&gt;", "((Int) -&gt; Unit)", "List&lt;(Int) -&gt; Unit&gt;"]:
            with self.subTest(receiver=receiver):
                self.assertEqual(
                    debt([f"LongMethod:A.kt$fun {receiver}.foo(a: Int)"],
                         [f"LongMethod:A.kt$fun {receiver}.foo(a: Int, b: Int)"]), [])

    def test_parameter_list_resolved_from_source(self):
        old_src = {"Sync.kt": ["class Sync {\n  fun upload(\n    a: Int,\n    b: List<Int>\n  ) {}\n}"]}
        new_src = {"Sync.kt": ["class Sync {\n  fun upload(\n    a: Int,\n    c: List<Int>\n  ) {}\n}"]}
        self.assertEqual(
            debt(["LongParameterList:Sync.kt$Sync$( a: Int, b: List&lt;Int&gt; )"],
                 ["LongParameterList:Sync.kt$Sync$( a: Int, c: List&lt;Int&gt; )"], old_src, new_src), [])

    def test_parameter_list_also_quoted_in_a_comment(self):
        src = lambda p: {"S.kt": [f"// see ({p}: Int)\nfun one({p}: Int) {{}}"]}
        self.assertEqual(
            debt(["LongParameterList:S.kt$(a: Int)"], ["LongParameterList:S.kt$(b: Int)"], src("a"), src("b")), [])

    def test_shared_parameter_list_of_two_functions(self):
        def src(p):
            return {"S.kt": [f"fun one({p}: Int) {{}}\n@Composable fun two({p}: Int) {{}}"]}
        self.assertEqual(
            debt(["LongParameterList:S.kt$(a: Int)"], ["LongParameterList:S.kt$(b: Int)"], src("a"), src("b")), [])

    def test_one_of_two_functions_sharing_a_list_changes(self):
        old_src = {"S.kt": ["fun one(a: Int) {}\nfun two(a: Int) {}"]}
        new_src = {"S.kt": ["fun one(b: Int) {}\nfun two(a: Int) {}"]}
        self.assertEqual(
            debt(["LongParameterList:S.kt$(a: Int)"],
                 ["LongParameterList:S.kt$(a: Int)", "LongParameterList:S.kt$(b: Int)"], old_src, new_src), [])

    def test_constructor_parameter_list(self):
        old_src = {"State.kt": ["class State internal constructor(\n val a: Int\n)"]}
        new_src = {"State.kt": ["class State internal constructor(\n val b: Int\n)"]}
        self.assertEqual(
            debt(["LongParameterList:State.kt$State$( val a: Int )"],
                 ["LongParameterList:State.kt$State$( val b: Int )"], old_src, new_src), [])

    def test_removal_and_unchanged_entries(self):
        self.assertEqual(debt([FUN_OLD, "TooManyFunctions:A.kt$A"], ["TooManyFunctions:A.kt$A"]), [])


class AdditionsFail(unittest.TestCase):
    def test_genuine_addition(self):
        self.assertEqual(debt([FUN_OLD], [FUN_OLD, "LongMethod:X.kt$fun x()"]), ["LongMethod:X.kt$fun x()"])

    def test_function_swap_across_names(self):
        self.assertEqual(debt(["LongMethod:A.kt$fun bar(a: Int)"], ["LongMethod:A.kt$fun baz(a: Int)"]),
                         ["LongMethod:A.kt$fun baz(a: Int)"])

    def test_extension_swap_across_receivers(self):
        self.assertEqual(debt(["LongMethod:A.kt$fun String.foo()"], ["LongMethod:A.kt$fun Int.foo()"]),
                         ["LongMethod:A.kt$fun Int.foo()"])

    def test_class_swap_across_names(self):
        self.assertEqual(debt(["TooManyFunctions:A.kt$Foo : X"], ["TooManyFunctions:A.kt$Bar : X"]),
                         ["TooManyFunctions:A.kt$Bar : X"])

    def test_swap_across_rules_files_or_containers(self):
        for added in ["LongParameterList:A.kt$fun bar(a: Int, b: Int)",
                      "LongMethod:B.kt$fun bar(a: Int, b: Int)",
                      "LongMethod:A.kt$Cls$fun bar(a: Int, b: Int)"]:
            with self.subTest(added=added):
                self.assertEqual(debt(["LongMethod:A.kt$fun bar(a: Int)"], [added]), [added])

    def test_swap_from_a_constructor_to_a_same_named_function(self):
        self.assertEqual(
            debt(["LongParameterList:S.kt$S$(a: Int)"], ["LongParameterList:S.kt$S$(b: Int)"],
                 {"S.kt": ["class S(a: Int)"]}, {"S.kt": ["class S { fun S(b: Int) {} }"]}),
            ["LongParameterList:S.kt$S$(b: Int)"])

    def test_two_overloads_against_one_removed(self):
        added = ["LongMethod:A.kt$fun bar(a: Int, b: Int)", "LongMethod:A.kt$fun bar(a: Long)"]
        flagged = debt(["LongMethod:A.kt$fun bar(a: Int)"], added)
        self.assertEqual(len(flagged), 1)
        self.assertIn(flagged[0], added)

    def test_unresolved_parameter_list_is_compared_whole(self):
        self.assertEqual(debt(["LongParameterList:S.kt$(a: Int)"], ["LongParameterList:S.kt$(b: Int)"]),
                         ["LongParameterList:S.kt$(b: Int)"])

    def test_parameter_list_swap_across_names(self):
        self.assertEqual(
            debt(["LongParameterList:S.kt$(a: Int)"], ["LongParameterList:S.kt$(b: Int)"],
                 {"S.kt": ["fun one(a: Int) {}"]}, {"S.kt": ["fun two(b: Int) {}"]}),
            ["LongParameterList:S.kt$(b: Int)"])

    def test_property_losing_its_kdoc_is_a_swap(self):
        self.assertEqual(
            debt(["TopLevelPropertyNaming:T.kt$/** Alpha of a band. */ const val BandAlpha = 0.08f"],
                 ["TopLevelPropertyNaming:T.kt$const val BandAlpha = 0.08f"]),
            [])

    def test_property_swap_across_names(self):
        added = "TopLevelPropertyNaming:T.kt$const val RowAlpha = 0.06f"
        self.assertEqual(debt(["TopLevelPropertyNaming:T.kt$const val BandAlpha = 0.08f"], [added]), [added])

    def test_file_level_entry_is_compared_whole(self):
        added = "TooManyFunctions:B.kt$ee.nano.B.kt"
        self.assertEqual(debt(["TooManyFunctions:A.kt$ee.nano.A.kt"], [added]), [added])

    def test_duplicate_id_counts_twice(self):
        self.assertEqual(debt(["LongMethod:A.kt$fun a()"], ["LongMethod:A.kt$fun a()"] * 2), ["LongMethod:A.kt$fun a()"])


class BaselineParsing(unittest.TestCase):
    def test_ids_from_both_sections_outside_comments(self):
        xml = ("<SmellBaseline><ManuallySuppressedIssues><ID>A:B.kt$c</ID></ManuallySuppressedIssues>"
               "<!-- <ID>LongMethod:Old.kt$fun old()</ID> -->"
               "<CurrentIssues>\n    <ID>LongMethod:A.kt$fun a()</ID>\n</CurrentIssues></SmellBaseline>")
        self.assertEqual(check.baseline_ids(xml), Counter(["A:B.kt$c", "LongMethod:A.kt$fun a()"]))


def _baseline(*ids):
    return "<SmellBaseline><CurrentIssues>" + "".join(f"<ID>{i}</ID>" for i in ids) + "</CurrentIssues></SmellBaseline>"


class CheckRange(unittest.TestCase):

    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.repo = Path(self._tmp.name)
        self._cwd = os.getcwd()
        os.chdir(self.repo)
        self.git("init", "-q")
        self.git("config", "user.email", "t@example.invalid")
        self.git("config", "user.name", "t")
        self.git("config", "commit.gpgsign", "false")
        self.commit("start", {"README": "x"})
        self.base = self.git("rev-parse", "HEAD").strip()

    def tearDown(self):
        os.chdir(self._cwd)
        self._tmp.cleanup()

    def git(self, *args):
        return subprocess.run(["git", *args], check=True, capture_output=True, text=True).stdout

    def commit(self, message, files=None, delete=None):
        for path, text in (files or {}).items():
            p = self.repo / path
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text)
            self.git("add", path)
        if delete:
            self.git("rm", "-q", delete)
        self.git("commit", "-q", "-m", message)

    def run_check(self):
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            status = check.main(["check", self.base, "HEAD"])
        return status, out.getvalue()

    def test_swap_passes_and_addition_fails_naming_commit_and_id(self):
        self.commit("create", {check.BASELINE: _baseline("LongMethod:A.kt$fun a(x: Int)")})
        self.commit("swap", {check.BASELINE: _baseline("LongMethod:A.kt$fun a(x: Int, y: Int)")})
        status, out = self.run_check()
        self.assertEqual(status, 0, out)
        self.assertIn("skipped (creates the baseline)", out)
        self.commit("grow", {check.BASELINE: _baseline("LongMethod:A.kt$fun a(x: Int, y: Int)", "LongMethod:B.kt$fun b()")})
        status, out = self.run_check()
        self.assertEqual(status, 1)
        self.assertIn("grow adds baseline entries", out)
        self.assertIn("LongMethod:B.kt$fun b()", out)

    def test_parameter_list_resolved_from_committed_sources(self):
        src = check.SOURCE_ROOTS[0] + "ee/S.kt"
        self.commit("create", {check.BASELINE: _baseline("LongParameterList:S.kt$(a: Int)"), src: "fun one(a: Int) {}"})
        self.commit("swap", {check.BASELINE: _baseline("LongParameterList:S.kt$(b: Int)"), src: "fun one(b: Int) {}"})
        self.assertEqual(self.run_check()[0], 0)

    def test_deleting_and_recreating_the_baseline_is_checked(self):
        self.commit("create", {check.BASELINE: _baseline("LongMethod:A.kt$fun a()")})
        self.commit("delete", delete=check.BASELINE)
        self.commit("recreate", {check.BASELINE: _baseline("LongMethod:A.kt$fun a()", "LongMethod:B.kt$fun b()")})
        status, out = self.run_check()
        self.assertEqual(status, 1)
        self.assertIn("recreate adds baseline entries", out)

    def test_unreadable_revision_fails_closed(self):
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            status = check.main(["check", "0" * 40, "HEAD"])
        self.assertEqual(status, 1)
        self.assertIn("::error", out.getvalue())


if __name__ == "__main__":
    unittest.main()
