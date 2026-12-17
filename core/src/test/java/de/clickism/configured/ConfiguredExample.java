/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured;

interface ConfiguredExample {
    Config CONFIG =
        Config.of("config.yml")
            .version(1)
            .appendDefaults()
            .header("""
                Example configuration file
                Using "Configured"!
                """)
            .sections(Database.class);

    ConfigOption<String> NAME =
        CONFIG.option("name", "John Smith")
            .description("Name of the user");

    ConfigOption<Integer> AGE =
        CONFIG.option("age", 18)
            .description("Age of the user")
            .onChange(value -> {
                System.out.println("Age changed to: " + value);
            });

    ConfigOption<Boolean> STUDENT =
        CONFIG.option("student", false)
            .description("Whether the user is a student or not");

    interface Database {
        ConfigSection SECTION = CONFIG.section("database")
            .description("Database connection settings");

        ConfigOption<String> HOST = SECTION.option("host", "localhost")
            .description("Hostname");

        ConfigOption<Integer> PORT = SECTION.option("port", 3306)
            .description("Port");
    }

    static void main(String[] args) {
        CONFIG.load();
        var name = NAME.get();
        var age = AGE.get();
        var student = STUDENT.get();
        var host = Database.HOST.get();
        var port = Database.PORT.get();
    }
}
