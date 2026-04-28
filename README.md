# SQLite Java Implementation

A hobby implementation of an SQLite database file parser and small query engine in Java. This project was built as a learning exercise to understand SQLite's on-disk format, B-trees, varints, record payloads, and simple query execution without relying on external database libraries.

This is not intended to be a production SQLite replacement. It supports a focused subset of SQLite behavior and is best read as a hands-on systems/database internals project.

## Table of Contents
- [Functional Capabilities](#functional-capabilities)
- [Current Limitations](#current-limitations)
- [Technical Implementation](#technical-implementation)
- [Project Structure](#project-structure)
- [Build & Run](#build--run)

---

## Functional Capabilities

### Supported Commands

#### 1. **Database Information (`.dbinfo`)**
Displays fundamental metadata about the SQLite database.

```bash
./your_program.sh path/to/database.db .dbinfo
```

**Output:**
```
database page size: 4096
number of tables: 5
```

#### 2. **List Tables (`.tables`)**
Lists all user-defined tables in the database (excludes SQLite internal tables).

```bash
./your_program.sh path/to/database.db .tables
```

**Output:**
```
users products orders invoices customers
```

#### 3. **Count Query (`SELECT COUNT(*) FROM ...`)**
Reads row-count metadata for simple/challenge database layouts.

```bash
./your_program.sh path/to/database.db "SELECT COUNT(*) FROM users"
```

**Output:**
```
1523
```

#### 4. **SELECT Query with Column Projection**
Retrieves specific columns from a table and displays results.

```bash
./your_program.sh path/to/database.db "SELECT id, name FROM users"
```

**Output:**
```
1|Alice
2|Bob
3|Charlie
```

#### 5. **WHERE Clause Filtering**
Filters rows based on equality conditions in WHERE clauses.

```bash
./your_program.sh path/to/database.db "SELECT id, email FROM users WHERE name = 'Alice'"
```

**Output:**
```
1|alice@example.com
```

### Query Features
- **Column Selection**: `SELECT col1, col2, col3 FROM table`
- **Filtering**: `WHERE column = 'value'` (equality conditions)
- **Index Optimization**: Uses matching simple indexes for supported equality `WHERE` clauses
- **Format**: Columns are pipe-separated (`|`), rows are newline-separated

---

## Current Limitations

This project intentionally implements a small, educational subset of SQLite:

- **Read-only**: No `INSERT`, `UPDATE`, `DELETE`, transactions, journaling, or WAL support.
- **Limited SQL grammar**: Supports simple `SELECT column FROM table`, `SELECT COUNT(*) FROM table`, and single equality `WHERE` clauses.
- **No joins or expressions**: No `JOIN`, `GROUP BY`, `ORDER BY`, aggregate functions beyond `COUNT(*)`, arithmetic expressions, aliases, or nested queries.
- **Basic type handling**: Handles the serial types needed for the challenge/sample databases, but it is not a complete SQLite type system implementation.
- **Simple schema parsing**: Column definitions are parsed from `CREATE TABLE` SQL with straightforward string parsing, so complex constraints or quoted identifiers may not work.
- **Index support is narrow**: Uses simple single-column indexes for equality filters when the schema shape matches expected patterns.
- **No production hardening**: Error handling, malformed database recovery, SQL injection concerns, and compatibility with arbitrary SQLite files are outside the current scope.
- **`COUNT(*)` caveat**: The current fast count reads page cell metadata and is best suited to the challenge databases; a fully general implementation should recursively count leaf table pages.

The goal is to demonstrate learning and exploration of database internals, not complete SQLite compatibility.

---

## Technical Implementation

### Architecture Overview

The project follows a layered architecture with clear separation of concerns:

```
Controller Layer (Input/Output)
    |
Service Layer (Query Orchestration)
    |
Focused Helpers (SQL, Schema, Table B-tree, Index B-tree, Formatting)
    |
Repository Layer (Data Access)
    |
SQLite Binary Format
```

### Core Components

#### 1. **DatabaseController** (`controller/DatabaseController.java`)
- Entry point for CLI commands
- Routes commands to appropriate service methods
- Handles user output and error reporting
- **Responsibility**: Command routing and output formatting

#### 2. **DatabaseService** (`service/DatabaseService.java`)
- Coordinates high-level database operations
- Delegates SQL parsing, schema reading, B-tree traversal, and result formatting
- **Key Methods**:
  - `getPageSize()`: Reads database page size from header
  - `getTableCount()`: Counts total tables
  - `getTableNames()`: Lists user-defined tables
  - `executeCountQuery()`: Efficient row counting
  - `extractColumnValues()`: Executes SELECT queries with optional WHERE filtering

#### 3. **Query Helpers** (`service/`)
- `SqlQueryParser`: Parses supported SELECT and COUNT query forms
- `SchemaReader`: Reads table/index schema records and column definitions
- `TableBTreeReader`: Traverses table B-trees for scans and rowid lookups
- `IndexBTreeReader`: Traverses index B-trees to find matching row IDs
- `QueryResultFormatter`: Applies filtering/projection and formats rows

#### 4. **DatabaseFileReader** (`repository/DatabaseFileReader.java`)
- Low-level file I/O operations
- Reads database pages from disk
- Opens cached random-access database handles for indexed lookups
- **Responsibility**: Binary file access

#### 5. **SQLiteParser** (`repository/SQLiteParser.java`)
- Parses SQLite binary format
- Decodes record payloads, leaf table cells, schema rows, varints, and serial types
- **Key Methods**:
  - `readPageSize()`: Parses header for page size
  - `readSchema()`: Extracts schema from master table
  - `readLeafTableCell()`: Decodes individual cell data
  - `readTableRecord()`: Converts a table cell into typed row values

### SQLite Binary Format Parsing

The implementation decodes SQLite's internal binary format:

#### Database Header (First 100 bytes)
- **Bytes 0-15**: Magic header (`SQLite format 3`)
- **Bytes 16-17**: Page size (big-endian)
- **Bytes 28-31**: Database file change counter
- **Bytes 64-67**: Schema cookie (version tracking)

#### Page Structure
- **Page Type** (Byte 0):
  - `0x0D`: Leaf table page (data rows)
  - `0x05`: Interior table page (B-tree index nodes)
  - `0x0A`: Leaf index page
  - `0x02`: Interior index page

#### B-tree Cell Format (Leaf Pages)
1. **Varint**: Payload length
2. **Varint**: Row ID (primary key)
3. **Cell Payload**: 
   - Header size (varint)
   - Serial types (varints for each column)
   - Column data (variable length based on serial type)

#### Serial Types
- `0`: NULL
- `1-6`: Integer values (1, 2, 3, 4, 6, 8 bytes)
- `7`: IEEE floating point
- `8-12`: Reserved
- `13+`: Text (odd) and BLOB (even) strings
  - For text: `(n-13)/2` is the byte length
  - For BLOB: `(n-12)/2` is the byte length

### Index Optimization

When a WHERE clause is present:
1. Scans schema to find matching index on the filtered column
2. If index found:
   - Navigates through index B-tree to find matching row IDs
   - Retrieves actual records from table using row IDs
3. If no index:
   - Falls back to full table scan
   - Filters rows in memory

**Index Page Navigation**:
- Interior pages contain cell pointers and child page references
- Leaf pages contain key-value pairs (indexed value to row ID)
- Binary search optimization for efficient navigation

### Query Execution Flow

```
User Input (SQL Query)
    |
SqlQueryParser - Parse supported SQL syntax
    |
SchemaReader - Load table metadata and column definitions
    |
DatabaseService - Validate selected/filter columns
    |
SchemaReader - Look for an index when WHERE is present
    |
Execute:
  |-- With Index: IndexBTreeReader finds row IDs, TableBTreeReader fetches rows
  `-- Without Index: TableBTreeReader scans table rows
    |
QueryResultFormatter - Apply projection/filtering
    |
Return formatted string
    |
Controller prints output
```

### Data Structures

#### Key Model Classes:
- **SelectQuery**: Parsed query (columns, table name, where clause)
- **SchemaRecord**: Table/index metadata from master table
- **TableRecord**: A single row with typed column values
- **LeafTableCell**: Raw cell data (row ID, serial types, field bytes)
- **ColumnDefinition**: Column name and type information
- **WhereClause**: Filter condition (column = value)
- **Varint**: SQLite's variable-length integer encoding

### Variable-Length Integer (Varint) Decoding
SQLite uses varint encoding to save space:
- 1 byte: Values 0-127 (MSB = 0)
- 2 bytes: Values 128-16383 (MSB = 1)
- Larger values: Up to 8 bytes total

**Parsing Algorithm**:
```
Read bytes one at a time
If MSB = 0: This is final byte
If MSB = 1: Continue to next byte
Combine all 7-bit payloads to get final value
```

---

## Project Structure

```
src/main/java/
|-- Main.java                              # Entry point
|-- controller/
|   `-- DatabaseController.java            # CLI command routing
|-- service/
|   |-- DatabaseService.java               # High-level orchestration
|   |-- SqlQueryParser.java                # Supported SQL parsing
|   |-- SchemaReader.java                  # sqlite_schema helpers
|   |-- TableBTreeReader.java              # Table B-tree traversal
|   |-- IndexBTreeReader.java              # Index B-tree traversal
|   `-- QueryResultFormatter.java          # Projection/filter formatting
|-- repository/
|   |-- DatabaseFile.java                  # Cached database file handle
|   |-- DatabaseFileReader.java            # File I/O
|   `-- SQLiteParser.java                  # Binary format parsing
|-- model/
|   |-- SelectQuery.java                   # Parsed query
|   |-- SchemaRecord.java                  # Table/index metadata
|   |-- TableRecord.java                   # Row data
|   |-- LeafTableCell.java                 # Cell data
|   |-- ColumnDefinition.java              # Column metadata
|   |-- TableInfo.java                     # Table summary
|   |-- WhereClause.java                   # Filter condition
|   `-- Varint.java                        # Variable-length integer
`-- util/
    `-- BinaryUtils.java                   # Binary data utilities
```

### Key Dependencies
- **Java 25**: Matches the CodeCrafters buildpack and Maven compiler target
- **No external libraries**: Pure Java implementation

---

## Build & Run

### Prerequisites
- Java 25
- Maven 3.6+

### Build
```bash
mvn clean compile
```

### Run
```bash
./your_program.sh <database_path> <command>
```

### Examples
```bash
# Display database info
./your_program.sh sample.db .dbinfo

# List tables
./your_program.sh sample.db .tables

# Count rows
./your_program.sh sample.db "SELECT COUNT(*) FROM users"

# Select columns
./your_program.sh sample.db "SELECT id, name FROM users"

# Filter with WHERE clause
./your_program.sh sample.db "SELECT email FROM users WHERE id = 5"
```

### Test Database
Download sample databases using:
```bash
bash download_sample_databases.sh
```

---

## Implementation Highlights

1. **No External Database Drivers**: Direct binary format parsing
2. **B-tree Navigation**: Efficient index traversal for filtered queries
3. **Page-Based Reads**: Reads SQLite pages directly from disk instead of using a database driver
4. **Varint Decoding**: Handles SQLite's compression format
5. **Type-Safe**: Java records and strong typing
6. **Clean Architecture**: Separation of concerns across layers
7. **Error Handling**: Graceful error messages for invalid queries

---

## Performance Characteristics

| Operation | Complexity | Notes |
|-----------|-----------|-------|
| `.dbinfo` | O(1) | Header read only |
| `.tables` | O(n) | Scans schema table |
| `COUNT(*)` | O(1) for current fast path | Reads root page cell metadata; full correctness for arbitrary multi-page tables would require recursive leaf counting |
| `SELECT columns` | O(n) | Full table scan |
| `SELECT columns WHERE` (with index) | O(log n + matches) | Index lookup plus table row fetches |
| `SELECT columns WHERE` (without index) | O(n) | Full table scan + filter |

---

## License & Attribution

This is a CodeCrafters challenge implementation demonstrating SQLite binary format understanding and database query engine concepts.
