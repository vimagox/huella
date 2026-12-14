# Variables and tables

One script, many cases. The steps name what changes as variables, and a table gives a value to each, one row per run:
the same steps for every weight, product or account, with a report per row.

## Variables in a script

`${name}` in a value or a target is a variable. A value that is only a variable can be written bare:

```
var weight = "12.5"

set     "Weight"            to ${weight}
press   button "Save"
expect  #status             shows "Saved ${weight} kg"
```

`var name = "value"` in the header gives a default. A name starts with a letter or `_`, then letters, digits, `_`, `.`
or `-`. `$${` stands for a literal `${`.

## Where a value comes from

From weakest to strongest:

1. the script's `var name = "default"`;
2. the values the run is given: `Player.options().variable("weight", "7")`, or `--var weight=7` on the command line;
3. the row of a table.

A variable that none of these gives fails its step with its name, and with a table, the run stops before anything
plays:

```
the script uses [food], which neither the table, the options nor the script gives
```

Values are text. A `${...}` inside a value stays as it is.

## Tables

A table is CSV: a header of variable names, then one line per row.

```
weight,food
12.5,Pears
0.3,Kiwis
"1,5",Apples
```

Quoted fields can hold commas, new lines and doubled quotes. `Table.csv(text, ';')` reads another separator. A table
can also be built in code:

```java
Table table = Table.columns("weight", "food")
        .row("12.5", "Pears")
        .row("0.3", "Kiwis")
        .build();
```

## Run once per row

```java
TableReport report = Player.playEach(script, table, () -> freshWindow(), Player.options());
assertTrue(report.toString(), report.passed());
```

Before each row, the callable runs on the UI thread and gives the window to play in: a new one, or the same one put
back as it was. A row must not begin where the one before ended. Each row stops at its first failure, and the next row
runs anyway. As text, the report is one line per row:

```
ok   row 1 {weight=12.5, food=Pears}
FAIL row 2 {weight=0.3, food=Kiwis}: step 2: no item "Kiwis" in #food; items: [Apples, Pears]
ok   row 3 {weight=1,5, food=Apples}
2 of 3 rows passed
```

`report.toJson()` has each row's index, values and whole report.

From the command line, `--table` does the same, starting the app fresh for each row:

```sh
java -jar huella-cli-0.1.0-all.jar run weigh.huella --table cases.csv \
     --classpath orders.jar --app com.example.orders.OrdersApp
```

## One script per row

To keep each case as a file of its own, `huella expand` writes one script per row, with the row's values as the
script's defaults:

```sh
java -jar huella-cli-0.1.0-all.jar expand weigh.huella --table cases.csv --out cases/
```

`cases/weigh-1.huella`, `cases/weigh-2.huella`... each run alone, and a copy with a step or two changed is a diff a
person can read.

## Secrets

A password is recorded as `${secret1}` and never kept. Give it to the run, not to a script:

```java
Player.options().variable("secret1", System.getenv("ORDERS_PASSWORD"))
```

On the command line, a column of the table keeps it out of the process list, which `--var` does not.
