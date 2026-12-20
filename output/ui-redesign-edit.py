from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

def write(relative, content):
    (ROOT / relative).write_text(content.strip() + '\n', encoding='utf-8')

def read(relative):
    return (ROOT / relative).read_text(encoding='utf-8-sig')

def replace(relative, before, after):
    text = read(relative)
    if before not in text:
        raise ValueError(f'Missing replacement in {relative}: {before[:90]}')
    write(relative, text.replace(before, after))
