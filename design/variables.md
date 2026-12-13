# Variables and many runs

One script, many cases: the steps name variables (`${weight}`), and a table gives a value to each of them, one row per
run.

```java
Table table = Table.csv(Files.newBufferedReader(Paths.get("weights.csv")));
TableReport report = Player.playEach(script, table, () -> freshWindow(), Player.options().variable("secret1", pw));
```

## Where a value comes from

From weakest to strongest:

1. the script's own `var name = "default"`;
2. the player's options (`Options.variable`, `Options.variables(map)`), such as a secret given once for every row;
3. the row.

A variable that none of these gives is an error before anything runs, and it names the variable: `the script uses
[food], which neither the table, the options nor the script gives`. With `Player.play` (one run), the same missing
variable fails its step.

Values are text. A `${...}` inside a value stays as it is and is not read as another variable.

## Tables

- `Table.columns("name", "food").row("Ana", "Pears").build()`, or `Table.of(listOfMaps)`.
- `Table.csv(text)`, or `Table.csv(text, ';')` for another separator. The first line is a header of variable names.
  Quoted fields can hold the separator, new lines and doubled quotes (RFC 4180). A byte-order mark and blank lines are
  skipped. An error names its line or row: `row 1: 1 values for 2 columns [name, weight]`.

## Running per row

`Player.playEach(script, table, start, options)` calls `start` on the UI thread before each row. It returns the window
to play in: a fresh one, or the same one put back as it was. A row must not start from where the row before it ended.
Each row runs like `Player.play`: it stops at its first failure, and the next row runs anyway.

`TableReport` has one `Report` per row. As text there is one line per row with its values and, when it failed, its step
and reason, then `2 of 3 rows passed`. As JSON, each row has its index, its values and its whole report.

## Next, perhaps

The aim in `design/direction.md` (many scripts from one, with small differences) also needs:
- a table inside the script itself, so one file carries its cases (a bug report, a scenario);
- one script including another (`run "login"`), for a start that many scripts share.

Both are in `PLAN.md`, Open, and both would change the format, which is why they are not here yet.
