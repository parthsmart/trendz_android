package com.example.staging

// Enabled practice drills from the website's js/drillCatalog.js.
// Start responses supply the actual questions and time limit.
internal data class ElementSpec(val title: String, val group: String, val count: Int, val seconds: Int, val hint: String)
internal val elementCatalogue = linkedMapOf(
    "day_codes" to ElementSpec("Day Codes", "Codes", 56, 60, "Type the day code (Sunday=1, Monday=2, Tuesday=3, Wednesday=4, Thursday=5, Friday=6, Saturday=0)."),
    "month_codes" to ElementSpec("Month Codes", "Codes", 56, 60, "Type the month code (Jan=1, Feb=4, Mar=4, Apr=0, May=2, Jun=5, Jul=0, Aug=3, Sep=6, Oct=1, Nov=4, Dec=6)."),
    "century_codes" to ElementSpec("Century Codes", "Codes", 56, 60, "Type the century code from the first two digits mod 4 (0→6, 1→4, 2→2, 3→0)."),
    "time_conversion" to ElementSpec("Conversion in Seconds", "Time", 25, 180, "Convert the given time into total seconds (commas optional)."),
    "squares_stage_1" to ElementSpec("Square - Stage 1 (1-25)", "Squares and cubes", 25, 60, "Type the exact square of each number (1 to 25)."),
    "squares_stage_2" to ElementSpec("Square - Stage 2 (26-50)", "Squares and cubes", 25, 75, "Type the exact square of each number (26 to 50)."),
    "squares_stage_3" to ElementSpec("Square - Stage 3 (51-75)", "Squares and cubes", 25, 100, "Type the exact square of each number (51 to 75)."),
    "squares_stage_4" to ElementSpec("Square - Stage 4 (76-100)", "Squares and cubes", 25, 120, "Type the exact square of each number (76 to 100)."),
    "squares_combined" to ElementSpec("Square - Combined (1-100)", "Squares and cubes", 100, 360, "Type the exact square of each number (1 to 100)."),
    "cubes_stage_1" to ElementSpec("Cube - Stage 1 (1-25)", "Squares and cubes", 25, 90, "Type the exact cube of each number (1 to 25)."),
    "cubes_stage_2" to ElementSpec("Cube - Stage 2 (26-50)", "Squares and cubes", 25, 110, "Type the exact cube of each number (26 to 50)."),
    "cubes_stage_3" to ElementSpec("Cube - Stage 3 (51-75)", "Squares and cubes", 25, 130, "Type the exact cube of each number (51 to 75)."),
    "cubes_stage_4" to ElementSpec("Cube - Stage 4 (76-100)", "Squares and cubes", 25, 150, "Type the exact cube of each number (76 to 100)."),
    "cubes_combined" to ElementSpec("Cube - Combined (1-100)", "Squares and cubes", 100, 480, "Type the exact cube of each number (1 to 100)."),
    "divide_by_4" to ElementSpec("Division by 4", "Division", 50, 60, "Type the whole-number quotient (n div 4), ignoring any remainder."),
    "divide_by_7" to ElementSpec("Division by 7", "Division", 50, 60, "Type only the remainder when divided by 7 (n mod 7)."),
    "prime_factors" to ElementSpec("Prime Factor", "Other", 20, 300, "Type the two prime factors separated by x, *, comma, or space (e.g. 13 x 97)."),
    "ratio" to ElementSpec("Ratio", "Other", 20, 300, "Type the simplified ratio in lowest terms as a/b (e.g. 4/7)."),
    "days_to_seconds" to ElementSpec("Days --> Seconds", "Time", 10, 300, "Convert the days between the two dates into seconds (years ignored, Feb = 28 days)."),
    "hours_to_seconds" to ElementSpec("Hours --> Seconds", "Time", 10, 120, "Type the number of seconds between the two times."),
    "minutes_to_seconds" to ElementSpec("Minutes --> Seconds", "Time", 10, 120, "Type the number of seconds between the two mm:ss times."),
    "number_to_be_squared" to ElementSpec("Number To Be Squared", "Squares and cubes", 20, 300, "Type the smallest whole number whose square is greater than the number shown."),
    "squares_3d_4d" to ElementSpec("3D - 4D Square", "Squares and cubes", 20, 300, "Type the exact square of each 3-digit or 4-digit number."),
)
