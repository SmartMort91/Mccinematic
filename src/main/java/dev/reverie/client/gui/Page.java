package dev.reverie.client.gui;

/** One section's content. {@link #build} adds widgets/labels into the content rectangle; it is called again on every rebuild. */
abstract class Page {

    protected final ReverieScreen ui;

    Page(ReverieScreen ui) {
        this.ui = ui;
    }

    /** Lays out the page inside the given content rectangle. */
    abstract void build(int x, int y, int w, int h);

    /** A value that changes whenever the page should be rebuilt on its own (live status); null = never. */
    Object stateKey() {
        return null;
    }
}
